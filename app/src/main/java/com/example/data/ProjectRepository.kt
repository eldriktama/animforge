package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.AnimationProject
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ProjectRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Pengguna harus masuk dengan Google terlebih dahulu.")
    }

    fun observeProjects(userId: String): Flow<List<AnimationProject>> = flow {
        require(userId.isNotBlank()) { "User ID tidak boleh kosong." }
        val path = "users/$userId/projects"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("projects")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AnimationProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveNewProject(project: AnimationProject): Result<String> {
        val uidPreview = auth.currentUser?.uid ?: "unauthenticated"
        var docPath = "users/$uidPreview/projects"
        return try {
            val uid = requireUserId()
            require(project.scenes.isNotEmpty()) { "Minimal 1 adegan diperlukan." }

            val docRef = db.collection("users").document(uid).collection("projects").document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "title" to project.title.trim().ifBlank { "Episode Animasi" }.take(120),
                "prompt" to project.prompt.trim().ifBlank { "Animasi otomatis" }.take(2000),
                "pipelineType" to project.pipelineType,
                "aspectRatio" to project.aspectRatio,
                "fps" to project.fps,
                "genre" to project.genre.take(80),
                "hookLine" to project.hookLine.take(300),
                "ctaText" to project.ctaText.take(200),
                "colorScriptMood" to project.colorScriptMood.take(250),
                "musicDirection" to project.musicDirection.take(250),
                "qcSummary" to project.qcSummary.take(600),
                "qcScore" to project.qcScore.coerceIn(0L, 100L),
                "episodeNumber" to project.episodeNumber.coerceIn(1L, 999L),
                "previousProjectId" to project.previousProjectId.take(128),
                "continuitySummary" to project.continuitySummary.take(800),
                "narrationScript" to project.narrationScript.take(6000),
                "audioDurationMs" to project.audioDurationMs.coerceIn(0L, 3_600_000L),
                "characters" to project.characters.take(8).map { it.toMap() },
                "scenes" to project.scenes.take(16).map { it.toMap() },
                "directorNotes" to project.directorNotes.take(20).map { it.toMap() },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProject(project: AnimationProject): Result<Unit> {
        val uidPreview = auth.currentUser?.uid ?: "unauthenticated"
        var docPath = "users/$uidPreview/projects/${project.id}"
        return try {
            val uid = requireUserId()
            require(project.id.isNotBlank()) { "ID proyek tidak boleh kosong saat memperbarui." }
            require(project.scenes.isNotEmpty()) { "Minimal 1 adegan diperlukan." }

            val docRef = db.collection("users")
                .document(uid)
                .collection("projects")
                .document(project.id)
            docPath = docRef.path

            docRef.update(
                mapOf(
                    "title" to project.title.trim().ifBlank { "Episode Animasi" }.take(120),
                    "prompt" to project.prompt.trim().ifBlank { "Animasi otomatis" }.take(2000),
                    "pipelineType" to project.pipelineType,
                    "aspectRatio" to project.aspectRatio,
                    "fps" to project.fps,
                    "genre" to project.genre.take(80),
                    "hookLine" to project.hookLine.take(300),
                    "ctaText" to project.ctaText.take(200),
                    "colorScriptMood" to project.colorScriptMood.take(250),
                    "musicDirection" to project.musicDirection.take(250),
                    "qcSummary" to project.qcSummary.take(600),
                    "qcScore" to project.qcScore.coerceIn(0L, 100L),
                    "episodeNumber" to project.episodeNumber.coerceIn(1L, 999L),
                    "previousProjectId" to project.previousProjectId.take(128),
                    "continuitySummary" to project.continuitySummary.take(800),
                    "narrationScript" to project.narrationScript.take(6000),
                    "audioDurationMs" to project.audioDurationMs.coerceIn(0L, 3_600_000L),
                    "characters" to project.characters.take(8).map { it.toMap() },
                    "scenes" to project.scenes.take(16).map { it.toMap() },
                    "directorNotes" to project.directorNotes.take(20).map { it.toMap() },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        val uidPreview = auth.currentUser?.uid ?: "unauthenticated"
        var docPath = "users/$uidPreview/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "ID proyek tidak valid." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("projects")
                .document(projectId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
