package com.example.data

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Navigation and profile share listeners; the last subscriber removes them. */
object PanelNotificationStore {
    data class Key(val uid: String, val role: String, val secondary: String, val adminClaim: Boolean)
    private val _queues = MutableStateFlow<Map<NotificationPanel, Set<String>>>(emptyMap())
    val queues = _queues.asStateFlow()
    private var key: Key? = null
    private var consumers = 0
    private val listeners = mutableListOf<ListenerRegistration>()

    @Synchronized fun acquire(next: Key) {
        if (key != next) {
            listeners.forEach { it.remove() }; listeners.clear()
            _queues.value = emptyMap(); PanelReadRepository.updateVersions(emptyMap()); PanelReadRepository.updateRead(emptySet())
            consumers = 0; key = next
            if (next.uid.isNotBlank()) {
                val db = FirebaseFirestore.getInstance()
                var legacyReads = emptySet<String>()
                var profileReads = emptySet<String>()
                listeners += db.collection("users").document(next.uid).addSnapshotListener { snapshot, error ->
                    if (key == next && error == null) {
                        profileReads = (snapshot?.get("panelReadKeys") as? List<*>)?.filterIsInstance<String>().orEmpty().toSet()
                        PanelReadRepository.updateRead(legacyReads + profileReads)
                    }
                }
                listeners += db.collection("users").document(next.uid).collection("panel_reads").addSnapshotListener { snapshot, error ->
                    if (key == next && error == null) {
                        legacyReads = snapshot?.documents.orEmpty().map { it.id }.toSet()
                        PanelReadRepository.updateRead(legacyReads + profileReads)
                    }
                }
            }
        }
        consumers++
    }

    @Synchronized fun release(source: Key) {
        if (key != source) return
        consumers--
        if (consumers <= 0) {
            listeners.forEach { it.remove() }; listeners.clear()
            _queues.value = emptyMap(); PanelReadRepository.updateVersions(emptyMap()); PanelReadRepository.updateRead(emptySet()); key = null; consumers = 0
        }
    }
}
