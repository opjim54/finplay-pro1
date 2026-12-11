package com.example.data.backup

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.data.local.FinanceProfileEntity
import com.example.data.local.KeepNoteEntity
import com.example.data.local.TaskItemEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskRepeat
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

@Keep
@IgnoreExtraProperties
data class SyncedProfileDto(
    val docId: String = "",
    val userId: String = "",
    val profileId: Long = 0L,
    val name: String = "",
    val iconKey: String = "person",
    val colorHex: Long = 0xFF047857,
    val description: String = "",
    val isDefault: Boolean = false,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class SyncedNoteDto(
    val docId: String = "",
    val userId: String = "",
    val profileId: Long = 0L,
    val noteId: Long = 0L,
    val title: String = "",
    val content: String = "",
    val colorHex: Long = 0xFFFFFFFF,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isTrashed: Boolean = false,
    val tagsCsv: String = "",
    val checklistJson: String = "[]",
    val reminderAt: Long? = null,
    val noteFormat: String = "RICH",
    val blocksJson: String = "[]",
    val attachmentsJson: String = "[]",
    val urlLink: String = "",
    val isFavorite: Boolean = false,
    val isLocked: Boolean = false,
    val versionCount: Int = 1,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class SyncedTaskListDto(
    val docId: String = "",
    val userId: String = "",
    val profileId: Long = 0L,
    val listId: Long = 0L,
    val name: String = "",
    val colorHex: Long = 0xFF046C4E,
    val isSystemDefault: Boolean = false,
    val sortOrder: Int = 0,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class SyncedTaskItemDto(
    val docId: String = "",
    val userId: String = "",
    val profileId: Long = 0L,
    val taskId: Long = 0L,
    val listId: Long = 1L,
    val title: String = "",
    val description: String = "",
    val priority: String = TaskPriority.MEDIUM.name,
    val categoryLabel: String = "My Tasks",
    val dueAt: Long? = null,
    val reminderAt: Long? = null,
    val repeatRule: String = TaskRepeat.NONE.name,
    val subtasksJson: String = "[]",
    val isCompleted: Boolean = false,
    val completedAt: Long? = null,
    val isStarred: Boolean = false,
    val manualOrder: Int = 0,
    val repeatInterval: Int = 1,
    val repeatUnit: String = "DAY",
    val repeatUntilAt: Long? = null,
    val repeatRemainingCount: Int? = null,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

/**
 * Real-time Firebase Firestore synchronization engine for User Profiles, Notes, Task Lists,
 * and Task Items with strict profile-specific subcollection segregation:
 *
 *   /users/{userId}/profiles/p_{profileId}
 *   /users/{userId}/profiles/p_{profileId}/notes/n_{noteId}
 *   /users/{userId}/profiles/p_{profileId}/task_lists/l_{listId}
 *   /users/{userId}/profiles/p_{profileId}/task_items/t_{taskId}
 *
 * Every outbound write attaches both `userId` and `profileId`, and every inbound snapshot
 * verifies `doc.profileId == expectedProfileId` before merging into Room, guaranteeing zero
 * cross-profile data leakage both locally and in Firestore.
 */
class FirestoreProfileWorkspaceSync(
    private val context: Context,
    private val firestoreProvider: () -> FirebaseFirestore = {
        val dbId = context.getString(R.string.firestore_database_id)
        FirebaseFirestore.getInstance(dbId)
    }
) {
    companion object {
        private const val MAX_TITLE_LEN = 240
        private const val MAX_CONTENT_LEN = 64_000
        private const val MAX_JSON_LEN = 128_000

        fun profileDocId(profileId: Long): String = "p_$profileId"
        fun noteDocId(noteId: Long): String = "n_$noteId"
        fun taskListDocId(listId: Long): String = "l_$listId"
        fun taskItemDocId(taskId: Long): String = "t_$taskId"
    }

    fun currentFirebaseUid(): String? = runCatching { Firebase.auth.currentUser?.uid }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }

    fun observeFirebaseUid(): Flow<String?> = callbackFlow {
        val auth = runCatching { Firebase.auth }.getOrNull()
        if (auth == null) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.uid?.takeIf { it.isNotBlank() })
        }
        trySend(auth.currentUser?.uid?.takeIf { it.isNotBlank() })
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    private fun profilesCollection(uid: String) =
        firestoreProvider().collection("users").document(uid).collection("profiles")

    private fun profileDocument(uid: String, profileId: Long) =
        profilesCollection(uid).document(profileDocId(profileId))

    private fun notesCollection(uid: String, profileId: Long) =
        profileDocument(uid, profileId).collection("notes")

    private fun taskListsCollection(uid: String, profileId: Long) =
        profileDocument(uid, profileId).collection("task_lists")

    private fun taskItemsCollection(uid: String, profileId: Long) =
        profileDocument(uid, profileId).collection("task_items")

    // ── REAL-TIME SNAPSHOT LISTENERS (STRICTLY PROFILE-SEGREGATED) ─────────────

    fun observeProfiles(firebaseUid: String): Flow<List<SyncedProfileDto>> = callbackFlow {
        if (firebaseUid.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val path = "users/$firebaseUid/profiles"
        val registration = profilesCollection(firebaseUid)
            .orderBy("profileId", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    return@addSnapshotListener
                }
                val items = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toSyncedProfileDto(firebaseUid)
                }
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    fun observeProfileNotes(firebaseUid: String, profileId: Long): Flow<List<SyncedNoteDto>> = callbackFlow {
        if (firebaseUid.isBlank() || profileId <= 0L) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val path = "users/$firebaseUid/profiles/${profileDocId(profileId)}/notes"
        val registration = notesCollection(firebaseUid, profileId)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    return@addSnapshotListener
                }
                // Strict segregation guard: reject any doc whose embedded profileId != target profileId
                val items = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toSyncedNoteDto(firebaseUid, profileId)
                }
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    fun observeProfileTaskLists(firebaseUid: String, profileId: Long): Flow<List<SyncedTaskListDto>> = callbackFlow {
        if (firebaseUid.isBlank() || profileId <= 0L) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val path = "users/$firebaseUid/profiles/${profileDocId(profileId)}/task_lists"
        val registration = taskListsCollection(firebaseUid, profileId)
            .orderBy("sortOrder", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    return@addSnapshotListener
                }
                val items = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toSyncedTaskListDto(firebaseUid, profileId)
                }
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    fun observeProfileTaskItems(firebaseUid: String, profileId: Long): Flow<List<SyncedTaskItemDto>> = callbackFlow {
        if (firebaseUid.isBlank() || profileId <= 0L) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val path = "users/$firebaseUid/profiles/${profileDocId(profileId)}/task_items"
        val registration = taskItemsCollection(firebaseUid, profileId)
            .orderBy("manualOrder", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    return@addSnapshotListener
                }
                val items = snapshot?.documents.orEmpty().mapNotNull { doc ->
                    doc.toSyncedTaskItemDto(firebaseUid, profileId)
                }
                trySend(items)
            }
        awaitClose { registration.remove() }
    }

    // ── REAL-TIME OUTBOUND WRITES (WITH SERVER TIMESTAMPS & NULL STRIPPING) ────

    suspend fun upsertProfile(profile: FinanceProfileEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentFirebaseUid() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        if (profile.id <= 0L) return@withContext Result.failure(IllegalArgumentException("Invalid profileId"))
        val docId = profileDocId(profile.id)
        val path = "users/$uid/profiles/$docId"
        try {
            val docRef = profileDocument(uid, profile.id)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            val payload = linkedMapOf<String, Any?>(
                "userId" to uid,
                "profileId" to profile.id,
                "name" to profile.name.trim().ifBlank { "Personal" }.take(64),
                "iconKey" to profile.iconKey.trim().ifBlank { "person" }.take(48),
                "colorHex" to profile.colorHex,
                "description" to profile.description.trim().take(240),
                "isDefault" to profile.isDefault,
                "createdAt" to (existing?.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload, SetOptions.merge()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProfileAndSubcollections(profileId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentFirebaseUid() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        if (profileId <= 0L) return@withContext Result.failure(IllegalArgumentException("Invalid profileId"))
        val docId = profileDocId(profileId)
        val path = "users/$uid/profiles/$docId"
        try {
            val subCollections = listOf(
                notesCollection(uid, profileId),
                taskListsCollection(uid, profileId),
                taskItemsCollection(uid, profileId)
            )
            for (col in subCollections) {
                val snap = col.get().await()
                if (!snap.isEmpty) {
                    val batch = firestoreProvider().batch()
                    snap.documents.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            profileDocument(uid, profileId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertNote(note: KeepNoteEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentFirebaseUid() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        if (note.id <= 0L || note.profileId <= 0L) {
            return@withContext Result.failure(IllegalArgumentException("Invalid noteId or profileId"))
        }
        val docId = noteDocId(note.id)
        val path = "users/$uid/profiles/${profileDocId(note.profileId)}/notes/$docId"
        try {
            val docRef = notesCollection(uid, note.profileId).document(docId)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            val payload = linkedMapOf<String, Any?>(
                "userId" to uid,
                "profileId" to note.profileId,
                "noteId" to note.id,
                "title" to note.title.take(MAX_TITLE_LEN),
                "content" to note.content.take(MAX_CONTENT_LEN),
                "colorHex" to note.colorHex,
                "isPinned" to note.isPinned,
                "isArchived" to note.isArchived,
                "isTrashed" to note.isTrashed,
                "tagsCsv" to note.tagsCsv.take(500),
                "checklistJson" to note.checklistJson.take(MAX_JSON_LEN),
                "reminderAt" to note.reminderAt,
                "noteFormat" to note.noteFormat.ifBlank { "RICH" }.take(24),
                "blocksJson" to note.blocksJson.take(MAX_JSON_LEN),
                "attachmentsJson" to note.attachmentsJson.take(MAX_JSON_LEN),
                "urlLink" to note.urlLink.take(1024),
                "isFavorite" to note.isFavorite,
                "isLocked" to note.isLocked,
                "versionCount" to note.versionCount.coerceAtLeast(1),
                "clientUpdatedAt" to note.updatedAt,
                "createdAt" to (existing?.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteNote(profileId: Long, noteId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentFirebaseUid() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        if (profileId <= 0L || noteId <= 0L) return@withContext Result.failure(IllegalArgumentException("Invalid ids"))
        val path = "users/$uid/profiles/${profileDocId(profileId)}/notes/${noteDocId(noteId)}"
        try {
            notesCollection(uid, profileId).document(noteDocId(noteId)).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertTaskList(list: TaskListEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentFirebaseUid() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        if (list.id <= 0L || list.profileId <= 0L) {
            return@withContext Result.failure(IllegalArgumentException("Invalid listId or profileId"))
        }
        val docId = taskListDocId(list.id)
        val path = "users/$uid/profiles/${profileDocId(list.profileId)}/task_lists/$docId"
        try {
            val docRef = taskListsCollection(uid, list.profileId).document(docId)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            val payload = linkedMapOf<String, Any?>(
                "userId" to uid,
                "profileId" to list.profileId,
                "listId" to list.id,
                "name" to list.name.trim().ifBlank { "My Tasks" }.take(80),
                "colorHex" to list.colorHex,
                "isSystemDefault" to list.isSystemDefault,
                "sortOrder" to list.sortOrder.coerceIn(0, 10000),
                "createdAt" to (existing?.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTaskList(profileId: Long, listId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentFirebaseUid() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        if (profileId <= 0L || listId <= 0L) return@withContext Result.failure(IllegalArgumentException("Invalid ids"))
        val path = "users/$uid/profiles/${profileDocId(profileId)}/task_lists/${taskListDocId(listId)}"
        try {
            taskListsCollection(uid, profileId).document(taskListDocId(listId)).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertTaskItem(task: TaskItemEntity): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentFirebaseUid() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        if (task.id <= 0L || task.profileId <= 0L) {
            return@withContext Result.failure(IllegalArgumentException("Invalid taskId or profileId"))
        }
        val docId = taskItemDocId(task.id)
        val path = "users/$uid/profiles/${profileDocId(task.profileId)}/task_items/$docId"
        try {
            val docRef = taskItemsCollection(uid, task.profileId).document(docId)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            val payload = linkedMapOf<String, Any?>(
                "userId" to uid,
                "profileId" to task.profileId,
                "taskId" to task.id,
                "listId" to task.listId,
                "title" to task.title.trim().ifBlank { "Untitled Task" }.take(MAX_TITLE_LEN),
                "description" to task.description.take(4000),
                "priority" to task.priority.name,
                "categoryLabel" to task.categoryLabel.take(80),
                "dueAt" to task.dueAt,
                "reminderAt" to task.reminderAt,
                "repeatRule" to task.repeatRule.name,
                "subtasksJson" to task.subtasksJson.take(32_000),
                "isCompleted" to task.isCompleted,
                "completedAt" to task.completedAt,
                "isStarred" to task.isStarred,
                "manualOrder" to task.manualOrder.coerceIn(0, 100000),
                "repeatInterval" to task.repeatInterval.coerceIn(1, 3650),
                "repeatUnit" to task.repeatUnit.ifBlank { "DAY" }.take(16),
                "repeatUntilAt" to task.repeatUntilAt,
                "repeatRemainingCount" to task.repeatRemainingCount,
                "createdAt" to (existing?.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTaskItem(profileId: Long, taskId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = currentFirebaseUid() ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
        if (profileId <= 0L || taskId <= 0L) return@withContext Result.failure(IllegalArgumentException("Invalid ids"))
        val path = "users/$uid/profiles/${profileDocId(profileId)}/task_items/${taskItemDocId(taskId)}"
        try {
            taskItemsCollection(uid, profileId).document(taskItemDocId(taskId)).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ── SAFE DOCUMENT MAPPERS (ENFORCE PROFILE SEGREGATION ON READ) ────────────

    private fun DocumentSnapshot.estimatedMillis(field: String): Long {
        val ts = getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        return ts?.toDate()?.time ?: System.currentTimeMillis()
    }

    private fun DocumentSnapshot.toSyncedProfileDto(expectedUid: String): SyncedProfileDto? {
        val uid = getString("userId") ?: return null
        val pid = getLong("profileId") ?: return null
        if (uid != expectedUid || pid <= 0L || id != profileDocId(pid)) return null
        return SyncedProfileDto(
            docId = id,
            userId = uid,
            profileId = pid,
            name = getString("name") ?: "Personal",
            iconKey = getString("iconKey") ?: "person",
            colorHex = getLong("colorHex") ?: 0xFF047857,
            description = getString("description") ?: "",
            isDefault = getBoolean("isDefault") ?: false,
            createdAtMillis = estimatedMillis("createdAt"),
            updatedAtMillis = estimatedMillis("updatedAt")
        )
    }

    private fun DocumentSnapshot.toSyncedNoteDto(expectedUid: String, expectedProfileId: Long): SyncedNoteDto? {
        val uid = getString("userId") ?: return null
        val pid = getLong("profileId") ?: return null
        val nid = getLong("noteId") ?: return null
        if (uid != expectedUid || pid != expectedProfileId || nid <= 0L || id != noteDocId(nid)) return null
        return SyncedNoteDto(
            docId = id,
            userId = uid,
            profileId = pid,
            noteId = nid,
            title = getString("title") ?: "",
            content = getString("content") ?: "",
            colorHex = getLong("colorHex") ?: 0xFFFFFFFF,
            isPinned = getBoolean("isPinned") ?: false,
            isArchived = getBoolean("isArchived") ?: false,
            isTrashed = getBoolean("isTrashed") ?: false,
            tagsCsv = getString("tagsCsv") ?: "",
            checklistJson = getString("checklistJson") ?: "[]",
            reminderAt = getLong("reminderAt"),
            noteFormat = getString("noteFormat") ?: "RICH",
            blocksJson = getString("blocksJson") ?: "[]",
            attachmentsJson = getString("attachmentsJson") ?: "[]",
            urlLink = getString("urlLink") ?: "",
            isFavorite = getBoolean("isFavorite") ?: false,
            isLocked = getBoolean("isLocked") ?: false,
            versionCount = (getLong("versionCount") ?: 1L).toInt().coerceAtLeast(1),
            createdAtMillis = estimatedMillis("createdAt"),
            updatedAtMillis = getLong("clientUpdatedAt") ?: estimatedMillis("updatedAt")
        )
    }

    private fun DocumentSnapshot.toSyncedTaskListDto(expectedUid: String, expectedProfileId: Long): SyncedTaskListDto? {
        val uid = getString("userId") ?: return null
        val pid = getLong("profileId") ?: return null
        val lid = getLong("listId") ?: return null
        if (uid != expectedUid || pid != expectedProfileId || lid <= 0L || id != taskListDocId(lid)) return null
        return SyncedTaskListDto(
            docId = id,
            userId = uid,
            profileId = pid,
            listId = lid,
            name = getString("name") ?: "My Tasks",
            colorHex = getLong("colorHex") ?: 0xFF046C4E,
            isSystemDefault = getBoolean("isSystemDefault") ?: false,
            sortOrder = (getLong("sortOrder") ?: 0L).toInt(),
            createdAtMillis = estimatedMillis("createdAt"),
            updatedAtMillis = estimatedMillis("updatedAt")
        )
    }

    private fun DocumentSnapshot.toSyncedTaskItemDto(expectedUid: String, expectedProfileId: Long): SyncedTaskItemDto? {
        val uid = getString("userId") ?: return null
        val pid = getLong("profileId") ?: return null
        val tid = getLong("taskId") ?: return null
        if (uid != expectedUid || pid != expectedProfileId || tid <= 0L || id != taskItemDocId(tid)) return null
        return SyncedTaskItemDto(
            docId = id,
            userId = uid,
            profileId = pid,
            taskId = tid,
            listId = getLong("listId") ?: 1L,
            title = getString("title") ?: "",
            description = getString("description") ?: "",
            priority = getString("priority") ?: TaskPriority.MEDIUM.name,
            categoryLabel = getString("categoryLabel") ?: "My Tasks",
            dueAt = getLong("dueAt"),
            reminderAt = getLong("reminderAt"),
            repeatRule = getString("repeatRule") ?: TaskRepeat.NONE.name,
            subtasksJson = getString("subtasksJson") ?: "[]",
            isCompleted = getBoolean("isCompleted") ?: false,
            completedAt = getLong("completedAt"),
            isStarred = getBoolean("isStarred") ?: false,
            manualOrder = (getLong("manualOrder") ?: 0L).toInt(),
            repeatInterval = (getLong("repeatInterval") ?: 1L).toInt().coerceAtLeast(1),
            repeatUnit = getString("repeatUnit") ?: "DAY",
            repeatUntilAt = getLong("repeatUntilAt"),
            repeatRemainingCount = getLong("repeatRemainingCount")?.toInt(),
            createdAtMillis = estimatedMillis("createdAt"),
            updatedAtMillis = estimatedMillis("updatedAt")
        )
    }
}
