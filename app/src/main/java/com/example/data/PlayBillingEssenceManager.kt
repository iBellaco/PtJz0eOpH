package com.example.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.example.util.AppLanguage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Owns the Google Play Billing connection for consumable essence packs.
 * The backend validates and consumes every purchase; this class never edits a
 * balance directly and only forwards the Play purchase token to the callable.
 */
object PlayBillingEssenceManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var billingClient: BillingClient? = null
    private var connecting: CompletableDeferred<BillingResult>? = null
    private var productDetails: Map<String, ProductDetails> = emptyMap()
    private val _localizedPrices = MutableStateFlow<Map<String, String>>(emptyMap())
    val localizedPrices: StateFlow<Map<String, String>> = _localizedPrices
    private var recoveringPurchases = false
    private var pendingPurchase: CompletableDeferred<Result<Unit>>? = null

    suspend fun prepare(context: Context): Result<Unit> = withContext(Dispatchers.Main.immediate) {
        val client = client(context)
        val connection = connect(client)
        if (connection.responseCode != BillingClient.BillingResponseCode.OK) {
            return@withContext Result.failure(IllegalStateException(billingMessage(connection)))
        }
        val products = queryProducts(client)
        if (products.responseCode != BillingClient.BillingResponseCode.OK) {
            return@withContext Result.failure(IllegalStateException(billingMessage(products)))
        }
        if (!recoveringPurchases) {
            recoveringPurchases = true
            scope.launch { recoverPurchases(client) }
        }
        Result.success(Unit)
    }

    suspend fun purchase(context: Context, productId: String): Result<Unit> =
        withContext(Dispatchers.Main.immediate) {
            val ready = prepare(context)
            if (ready.isFailure) return@withContext ready
            val billing = billingClient
                ?: return@withContext Result.failure(IllegalStateException("Google Play Billing no está disponible."))
            val activity = context.findActivity()
                ?: return@withContext Result.failure(IllegalStateException("No se encontró una pantalla activa para abrir Google Play."))
            val details = queryProduct(billing, productId) ?: productDetails[productId]
                ?: return@withContext Result.failure(IllegalStateException(
                    "Google Play todavía no entrega los detalles de este paquete. Comprueba que su opción de compra esté activa e inténtalo de nuevo."
                ))
            val offer = details.oneTimePurchaseOfferDetailsList.orEmpty().firstOrNull()
                ?: details.oneTimePurchaseOfferDetails
                ?: return@withContext Result.failure(IllegalStateException(
                    "Google Play no devolvió una opción de compra activa para este paquete."
                ))
            val offerToken = offer.offerToken?.takeIf { it.isNotBlank() }
                ?: return@withContext Result.failure(IllegalStateException(
                    "Google Play devolvió una opción de compra incompleta para este paquete."
                ))
            if (pendingPurchase != null) {
                return@withContext Result.failure(IllegalStateException("Ya hay una compra en curso."))
            }

            val result = CompletableDeferred<Result<Unit>>()
            pendingPurchase = result
            val flow = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .setOfferToken(offerToken)
                        .build()
                ))
                .build()
            val launch = billing.launchBillingFlow(activity, flow)
            if (launch.responseCode != BillingClient.BillingResponseCode.OK) {
                pendingPurchase = null
                return@withContext Result.failure(IllegalStateException(
                    billingMessage(launch)
                ))
            }
            result.await()
        }

    private fun client(context: Context): BillingClient {
        billingClient?.let { return it }
        val created = BillingClient.newBuilder(context.applicationContext)
            .setListener { result, purchases -> onPurchasesUpdated(result, purchases) }
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
            )
            .build()
        billingClient = created
        return created
    }

    private suspend fun connect(client: BillingClient): BillingResult {
        if (client.isReady) return okResult()
        connecting?.let { return it.await() }
        val deferred = CompletableDeferred<BillingResult>()
        connecting = deferred
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                connecting = null
                deferred.complete(result)
            }

            override fun onBillingServiceDisconnected() {
                connecting = null
                if (!deferred.isCompleted) deferred.complete(
                    BillingResult.newBuilder()
                        .setResponseCode(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED)
                        .setDebugMessage("Billing service disconnected")
                        .build()
                )
            }
        })
        return deferred.await()
    }

    private suspend fun queryProducts(client: BillingClient): BillingResult =
        suspendCancellableCoroutine { continuation ->
            val products = EssenceProductCatalog.all.map {
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(it.productId)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            }
            client.queryProductDetailsAsync(
                QueryProductDetailsParams.newBuilder().setProductList(products).build()
            ) { result, details ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    cacheProducts(details.productDetailsList)
                }
                if (continuation.isActive) continuation.resume(result)
            }
            continuation.invokeOnCancellation { }
        }

    private suspend fun queryProduct(client: BillingClient, productId: String): ProductDetails? =
        suspendCancellableCoroutine { continuation ->
            val product = QueryProductDetailsParams.Product.newBuilder()
                .setProductId(productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
            client.queryProductDetailsAsync(
                QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()
            ) { result, details ->
                val found = if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    details.productDetailsList.firstOrNull { it.productId == productId }
                } else null
                found?.let { cacheProducts(listOf(it)) }
                if (continuation.isActive) continuation.resume(found)
            }
            continuation.invokeOnCancellation { }
        }

    private fun cacheProducts(products: List<ProductDetails>) {
        productDetails = productDetails + products.associateBy { it.productId }
        _localizedPrices.value = productDetails.mapNotNull { (id, details) ->
            val offer = details.oneTimePurchaseOfferDetailsList.orEmpty().firstOrNull()
                ?: details.oneTimePurchaseOfferDetails
            offer?.formattedPrice?.let { id to it }
        }.toMap()
    }

    private fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        scope.launch {
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                completePending(Result.failure(IllegalStateException(billingMessage(result))))
                return@launch
            }
            val purchased = purchases.orEmpty().filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            if (purchased.isEmpty()) {
                completePending(Result.failure(IllegalStateException("La compra no se completó.")))
                return@launch
            }
            val outcome = processPurchases(purchased)
            completePending(outcome)
        }
    }

    private suspend fun recoverPurchases(client: BillingClient) {
        suspendCancellableCoroutine<Unit> { continuation ->
            client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
            ) { result, purchases ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    scope.launch { processPurchases(purchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }) }
                }
                if (continuation.isActive) continuation.resume(Unit)
            }
            continuation.invokeOnCancellation { }
        }
    }

    private suspend fun processPurchases(purchases: List<Purchase>): Result<Unit> {
        for (purchase in purchases) {
            val productId = purchase.products.firstOrNull()
                ?: return Result.failure(IllegalStateException("Google Play devolvió una compra sin producto."))
            val result = runCatching {
                EconomyServiceClient.call(
                    action = "PURCHASE_ESSENCE",
                    fields = mapOf(
                        "productId" to productId,
                        "purchaseToken" to purchase.purchaseToken,
                        "packageName" to "com.wrcoach",
                        "language" to AppLanguage.current.value
                    ),
                    id = UUID.randomUUID().toString().replace("-", "")
                )
            }
            if (result.isFailure) {
                return Result.failure(result.exceptionOrNull() ?: IllegalStateException("No se pudo verificar la compra."))
            }
        }
        return Result.success(Unit)
    }

    private fun completePending(result: Result<Unit>) {
        val current = pendingPurchase ?: return
        pendingPurchase = null
        current.complete(result)
    }

    private fun okResult(): BillingResult = BillingResult.newBuilder()
        .setResponseCode(BillingClient.BillingResponseCode.OK)
        .setDebugMessage("OK")
        .build()

    private fun billingMessage(result: BillingResult): String = when (result.responseCode) {
        BillingClient.BillingResponseCode.USER_CANCELED -> "Compra cancelada."
        BillingClient.BillingResponseCode.ITEM_UNAVAILABLE -> "Este paquete aún no está disponible en Google Play."
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED -> "Google Play no está disponible. Comprueba tu conexión."
        else -> result.debugMessage.takeIf { it.isNotBlank() } ?: "Google Play Billing no está disponible."
    }

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current != null) {
            when (current) {
                is Activity -> return current
                is ContextWrapper -> current = current.baseContext
                else -> return null
            }
        }
        return null
    }
}
