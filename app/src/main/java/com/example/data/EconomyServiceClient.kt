package com.example.data

import com.example.util.AuthManager
import com.example.util.appTr
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Only a private command is submitted here. The trusted worker owns every balance and receipt. */
class EconomyPendingException : IllegalStateException(appTr(
    "La compra sigue siendo confirmada por el servicio. No la repitas; vuelve a consultar en unos segundos."))
class EconomyReviewException : IllegalStateException(appTr(
    "La compra quedó en recuperación automática. No la repitas; vuelve a consultar en unos segundos."))
class EconomyUnconfirmedException : IllegalStateException(com.google.firebase.FirebaseApp.getInstance()
    .applicationContext.getString(com.example.R.string.operation_unconfirmed))

object EconomyServiceClient {
    /** Keep administrative resolutions independent from the legacy user queue slot. */
    private fun usesIndependentRequestDocument(action: String): Boolean = action in setOf(
        "PURCHASE", "SPONSOR", "SPONSOR_RESOLVE", "PREMIUM_RESOLVE", "RESOLVE", "ADJUST", "PREMIUM_GRANT", "PREMIUM_REMOVE", "ROLE",
        "PURCHASE_ESSENCE"
    )

    private inline fun <T> withOperationStorage(block: () -> T): T = try { block() }
    catch (error: IllegalStateException) {
        throw IllegalStateException(com.google.firebase.FirebaseApp.getInstance().applicationContext
            .getString(com.example.R.string.operation_storage_failed), error)
    }

    private val operations = AccountOperationIds

    suspend fun call(
        action: String,
        fields: Map<String, Any> = emptyMap(),
        id: String = UUID.randomUUID().toString(),
        awaitQueuedResult: Boolean = true
    ): Map<String, Any> {
        val user = AuthManager.getAuth()?.currentUser ?: error(appTr("Inicia sesión"))
        check(!AuthManager.isGuestOrUnauthenticated(user)) { appTr("Inicia sesión") }
        var token = withTimeoutOrNull(10_000L) { user.getIdToken(false).await() }
            ?: throw IllegalStateException(appTr("No se pudo enviar la solicitud. Comprueba tu conexión y vuelve a intentarlo."))
        // Custom administrator claims can be granted while the admin panel is
        // already open. Refresh once for privileged operations so moderation
        // and administrator sponsorship do not fall through to a slow queue
        // merely because the cached ID token is stale.
        if (action in setOf("SPONSOR_RESOLVE", "PREMIUM_RESOLVE", "ADJUST", "RESOLVE", "ROLE", "PREMIUM_GRANT", "PREMIUM_REMOVE", "SPONSOR") &&
            token.claims["admin"] != true) {
            token = withTimeoutOrNull(10_000L) { user.getIdToken(true).await() } ?: token
        }
        check(AuthManager.getAuth()?.currentUser?.uid == user.uid) { appTr("Inicia sesión") }
        val admin = token.claims["admin"] == true
        val isPremiumPurchase = action == "PURCHASE"
        val isSponsorResolution = action == "SPONSOR_RESOLVE"
        // Staff actions must reach the callable directly. Reading an old queue
        // row first added several seconds to every approval/rejection and could
        // surface a false "pendiente" state while the server was available.
        // The server still verifies the signed admin claim and the target data.
        val isImmediateAdminAction = admin && action in setOf("SPONSOR_RESOLVE", "PREMIUM_RESOLVE", "ADJUST")
        val retryQueuedDirect = EconomyRequestPolicy.canRetryQueuedDirect(action, admin)
        val commandKey = EconomyRequestPolicy.operationKey(user.uid, action,
            if (action == "SPONSOR") fields + ("publicationId" to id) else fields)
        var directId = withOperationStorage { operations.reserve(commandKey, id) }
        // A sponsor decision is idempotent on the server and its advertisement
        // document is observed in real time. Retrying it directly is both faster
        // and safer for the dialog than waiting on stale fallback receipts first.
        val queued = if (isSponsorResolution || isImmediateAdminAction) null else try {
            val document = if (usesIndependentRequestDocument(action)) "${user.uid}~$directId" else user.uid
            withTimeoutOrNull(5_000L) { FirebaseFirestore.getInstance().collection("economy_requests")
                .document(document).get(Source.SERVER).await() }
        } catch (error: CancellationException) { throw error }
        catch (_: Exception) { null }
        val alreadyQueued = queued?.getString("status") in setOf("PENDING", "PROCESSING", "REVIEW")
        if (alreadyQueued) {
            val pending = queued?.get("payload") as? Map<*, *> ?: emptyMap<Any, Any>()
            if (!EconomyRequestPolicy.sameCommand(pending, fields + ("action" to action))) throw EconomyPendingException()
            directId = queued?.getString("operationId")?.takeIf { it.isNotBlank() } ?: throw EconomyReviewException()
            withOperationStorage { operations.adopt(commandKey, directId) }
            if (queued?.getString("status") == "REVIEW" && !retryQueuedDirect) throw EconomyReviewException()
        }
        val payload = fields + mapOf("action" to action, "id" to directId)
        // A previous process may have died after the server applied the command.
        // Read the receipt before resending; even if offline, reuse exactly the same ID.
        val previous = if (isSponsorResolution || isImmediateAdminAction) null else try {
            withTimeoutOrNull(5_000L) { FirebaseFirestore.getInstance().collection("economy_results")
                .document("${user.uid}~$directId").get(Source.SERVER).await() }
        } catch (error: CancellationException) { throw error }
        catch (_: Exception) { null }
        check(AuthManager.getAuth()?.currentUser?.uid == user.uid) { appTr("Inicia sesión") }
        if (previous?.getString("operationId") == directId) {
            when (previous.getString("status")) {
                "COMPLETED" -> {
                    @Suppress("UNCHECKED_CAST")
                    val result = previous.get("result") as? Map<String, Any>
                    if (result?.get("ok") == true) {
                        operations.complete(commandKey)
                        return result
                    }
                    throw EconomyReviewException()
                }
                "FAILED" -> {
                    operations.complete(commandKey)
                    throw IllegalStateException(appTr(previous.getString("error.message")
                        ?: "No se pudo completar la operación. Vuelve a intentarlo."))
                }
            }
        }
        // The callable is idempotent on the operation id. Let administrators
        // retry their privileged command even when a previous attempt left a
        // durable queue row; this avoids locking the admin UI behind a stale
        // pending request without permitting a second balance change.
        suspend fun directCall(timeoutMillis: Long): Map<String, Any>? {
            check(AuthManager.getAuth()?.currentUser?.uid == user.uid) { appTr("Inicia sesión") }
            return try {
                @Suppress("UNCHECKED_CAST")
                withTimeoutOrNull(timeoutMillis) {
                    FirebaseFunctions.getInstance("us-central1").getHttpsCallable("coachEconomy").call(payload).await().data as? Map<String, Any>
                } ?: error("direct_service_timeout")
            } catch (error: FirebaseFunctionsException) {
                if (error.code in setOf(FirebaseFunctionsException.Code.NOT_FOUND, FirebaseFunctionsException.Code.UNAVAILABLE,
                        FirebaseFunctionsException.Code.DEADLINE_EXCEEDED, FirebaseFunctionsException.Code.INTERNAL,
                        FirebaseFunctionsException.Code.UNKNOWN, FirebaseFunctionsException.Code.CANCELLED)) null
                else {
                    // Do not discard the retry identity on a transport or permission failure.
                    throw IllegalStateException(functionErrorMessage(error, action), error)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) { null }
        }

        var direct = if (alreadyQueued && !retryQueuedDirect) null else
            directCall(if (isSponsorResolution || isImmediateAdminAction) 12_000L else 15_000L)
        // A transient cold start or a refreshed admin token can make the first
        // callable attempt fail. Retry the same id once before creating a queue
        // row; server operations are idempotent on this identifier.
        if (direct == null && isImmediateAdminAction) direct = directCall(8_000L)
        direct?.let { result ->
            check(AuthManager.getAuth()?.currentUser?.uid == user.uid) { appTr("Inicia sesión") }
            if (result["ok"] == true) {
                operations.complete(commandKey)
                return result
            }
            throw IllegalStateException(appTr("No se pudo completar la operación. Vuelve a intentarlo."))
        }
        // A Premium purchase must never become a reservation in the fallback
        // queue. If the direct callable is unavailable, keep the same local
        // operation id so the user can retry safely after connectivity returns.
        if (isPremiumPurchase) throw EconomyUnconfirmedException()
        // Personal advertisements may use the trusted queue even for staff accounts.
        // The trusted worker verifies privileged commands again before applying them.
        check(EconomyRequestPolicy.canQueue(action, admin)) {
            appTr("No se pudo completar la operación. Vuelve a intentarlo.")
        }
        // The direct service is optional during migration. Keep the private queue as a
        // durable fallback and continue watching it instead of reporting a false success.
        // Sponsorships are independent requests. Do not reuse the legacy
        // per-user document, because one pending ad must not block later ads.
        val requestDocument = if (usesIndependentRequestDocument(action)) "${user.uid}~$directId" else user.uid
        val ref = FirebaseFirestore.getInstance().collection("economy_requests").document(requestDocument)
        val submission = try {
            withTimeoutOrNull(if (isSponsorResolution) 5_000L else 15_000L) {
                FirebaseFirestore.getInstance().runTransaction { tx ->
                    val current = tx.get(ref)
                    if (current.getString("status") in setOf("PENDING", "PROCESSING", "REVIEW")) {
                        val pending = current.get("payload") as? Map<*, *> ?: emptyMap<Any, Any>()
                        val same = EconomyRequestPolicy.sameCommand(pending, payload)
                        Triple(current.getString("operationId") ?: "", !same, current.getString("status") == "REVIEW")
                    } else {
                        tx.set(ref, mapOf("userId" to user.uid, "operationId" to directId, "payload" to payload,
                            "status" to "PENDING", "schema" to 2, "createdAt" to FieldValue.serverTimestamp(),
                            "authTime" to ((token.claims["auth_time"] as? Number)?.toLong() ?: 0L)))
                        Triple(directId, false, false)
                    }
                }.await()
            } ?: throw EconomyUnconfirmedException()
        } catch (error: FirebaseFirestoreException) {
            if (error.code in setOf(FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                    FirebaseFirestoreException.Code.ABORTED, FirebaseFirestoreException.Code.UNKNOWN)) {
                throw EconomyUnconfirmedException().apply { initCause(error) }
            }
            throw IllegalStateException(appTr(if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
                "No tienes permisos para esta operación" else "No se pudo enviar la solicitud. Comprueba tu conexión y vuelve a intentarlo."), error)
        }
        if (submission.third) throw EconomyReviewException()
        if (submission.second) throw EconomyPendingException()
        val operationId = submission.first
        check(operationId.isNotBlank()) { appTr("No se pudo completar la operación. Vuelve a intentarlo.") }
        withOperationStorage { operations.adopt(commandKey, operationId) }
        // Premium purchases can reach the durable queue when the first callable
        // times out even though the trusted service is already recovering. Retry
        // the exact same operation id after the queue write so it is settled
        // immediately when the callable is reachable; server idempotency keeps
        // this safe if the event-driven worker claimed the row at the same time.
        if (isPremiumPurchase && !alreadyQueued) {
            directCall(12_000L)?.let { result ->
                check(AuthManager.getAuth()?.currentUser?.uid == user.uid) { appTr("Inicia sesión") }
                if (result["ok"] == true) {
                    operations.complete(commandKey)
                    return result
                }
                throw IllegalStateException(appTr("No se pudo completar la operación. Vuelve a intentarlo."))
            }
        }
        // Administrative screens must remain usable while the scheduled worker processes
        // a durable request. Callers that opt out still receive the queued/pending state.
        if (!EconomyRequestPolicy.shouldAwaitQueuedResult(action, awaitQueuedResult)) {
            throw EconomyPendingException()
        }
        val result = withTimeoutOrNull(if (isPremiumPurchase) 18_000L else if (action == "SPONSOR_RESOLVE" || isImmediateAdminAction) 12_000L else 8_000L) {
            suspendCancellableCoroutine<Map<String, Any>> { continuation ->
                var listener: ListenerRegistration? = null
                listener = FirebaseFirestore.getInstance().collection("economy_results")
                    .document("${user.uid}~$operationId").addSnapshotListener { snapshot, error ->
                    if (!continuation.isActive) return@addSnapshotListener
                    if (error != null) {
                        continuation.resumeWithException(EconomyPendingException().apply { initCause(error) })
                        listener?.remove()
                    } else if (snapshot?.getString("operationId") == operationId) {
                        when (snapshot.getString("status")) {
                            "COMPLETED" -> {
                                @Suppress("UNCHECKED_CAST")
                                val completed = snapshot.get("result") as? Map<String, Any>
                                if (completed?.get("ok") == true) continuation.resume(completed)
                                else continuation.resumeWithException(IllegalStateException(appTr("No se pudo completar la operación. Vuelve a intentarlo.")))
                                listener?.remove()
                            }
                            "FAILED" -> {
                                operations.complete(commandKey)
                                continuation.resumeWithException(IllegalStateException(appTr(snapshot.getString("error.message")
                                    ?: "No se pudo completar la operación. Vuelve a intentarlo.")))
                                listener?.remove()
                            }
                        }
                    }
                }
                continuation.invokeOnCancellation { listener?.remove() }
                if (!continuation.isActive) listener?.remove()
            }
        }
        check(AuthManager.getAuth()?.currentUser?.uid == user.uid) { appTr("Inicia sesión") }
        if (result == null) {
            if (isPremiumPurchase) throw EconomyUnconfirmedException()
            throw EconomyPendingException()
        }
        operations.complete(commandKey)
        return result
    }

    private fun functionErrorMessage(error: FirebaseFunctionsException, action: String): String {
        val detail = error.message?.trim().orEmpty()
        if (detail.isNotBlank() && !detail.equals(error.code.name, ignoreCase = true)) return appTr(detail)
        if (action != "SPONSOR") return appTr(if (error.code == FirebaseFunctionsException.Code.PERMISSION_DENIED)
            "No tienes permisos para esta operación" else "No se pudo completar la operación. Vuelve a intentarlo.")
        return when (error.code) {
            FirebaseFunctionsException.Code.PERMISSION_DENIED -> appTr("Tu cuenta no tiene permiso para publicar anuncios.")
            FirebaseFunctionsException.Code.FAILED_PRECONDITION -> appTr("La publicación cambió o no cumple las condiciones actuales. Revisa el costo y los datos del anuncio.")
            FirebaseFunctionsException.Code.INVALID_ARGUMENT -> appTr("El anuncio contiene datos inválidos. Revisa título, descripción, duración y enlaces.")
            FirebaseFunctionsException.Code.ALREADY_EXISTS -> appTr("Este anuncio ya fue enviado. Revisa tus anuncios pendientes antes de repetirlo.")
            FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED -> appTr("No hay suficientes esencias azules para publicar este anuncio.")
            else -> appTr("No se pudo completar la operación. Código: ${error.code.name}.")
        }
    }

}
