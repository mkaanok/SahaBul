package com.halisaha.app.data.repository

import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Firestore koleksiyon referansları tek yerde (yazım hatalarını önler). */
object Fs {
    val db get() = Firebase.firestore
    val users get() = db.collection("users")
    val pitches get() = db.collection("pitches")
    val orders get() = db.collection("orders")
    val slots get() = db.collection("slots")
    fun cart(uid: String) = users.document(uid).collection("cart")
}

/**
 * Firestore'un "gerçek zamanlı dinleyicisini" (snapshot listener) Kotlin Flow'a çevirir.
 * Böylece veritabanında bir değişiklik olduğunda (örn. başka biri saat aldığında)
 * ekran otomatik güncellenir. Ekran kapanınca dinleyici kaldırılır (awaitClose).
 */
fun Query.asFlow(): Flow<QuerySnapshot> = callbackFlow {
    val registration = addSnapshotListener { snapshot, error ->
        if (error != null) {
            close(error); return@addSnapshotListener
        }
        if (snapshot != null) trySend(snapshot)
    }
    awaitClose { registration.remove() }
}

fun DocumentReference.asFlow(): Flow<DocumentSnapshot> = callbackFlow {
    val registration = addSnapshotListener { snapshot, error ->
        if (error != null) {
            close(error); return@addSnapshotListener
        }
        if (snapshot != null) trySend(snapshot)
    }
    awaitClose { registration.remove() }
}
