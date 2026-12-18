package com.astera.wallet.service

import com.astera.wallet.model.AiUsage
import com.astera.wallet.model.Membership
import com.astera.wallet.model.ServiceResult
import com.astera.wallet.model.SpendingLimitSettings
import com.astera.wallet.util.LimitPeriod
import com.astera.wallet.util.OperationType
import com.astera.wallet.util.currentMonthKey
import com.astera.wallet.util.friendlyFirestoreMessage
import com.astera.wallet.util.handleFirestoreError
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/** Masa aktif Astera Plus sejak pembayaran. */
const val PLUS_DURATION_MS = 30L * 24 * 60 * 60 * 1000

const val PLUS_PRICE = 19_000L

/** Jatah chat paket Gratis per bulan. */
const val FREE_MONTHLY_TOKENS = 8L

fun Membership?.expiresAt(): Date? = this?.paidAt?.toDate()?.let { Date(it.time + PLUS_DURATION_MS) }

fun Membership?.isActive(now: Date = Date()): Boolean = expiresAt()?.after(now) == true

/** Token yang sudah dipakai bulan ini (dokumen bulan lalu dianggap 0). */
fun AiUsage?.usedThisMonth(now: Date = Date()): Long = if (this != null && monthKey == currentMonthKey(now)) used else 0L

/** Data Asisten Astera di Firestore: kuota token, keanggotaan Plus, dan batas belanja. */
class AssistantService(private val db: FirebaseFirestore) {

  fun observeUsage(uid: String): Flow<AiUsage?> =
    db.collection("ai_usage").document(uid).snapshots().map { it.toObject(AiUsage::class.java) }

  fun observeMembership(uid: String): Flow<Membership?> =
    db.collection("memberships").document(uid).snapshots().map {
      it.toObject(Membership::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    }

  fun observeLimits(uid: String): Flow<SpendingLimitSettings?> =
    db.collection("spending_limits").document(uid).snapshots().map { it.toObject(SpendingLimitSettings::class.java) }

  /** Memotong satu token setelah asisten berhasil menjawab (aturan K08). */
  suspend fun consumeToken(uid: String): ServiceResult<Unit> {
    val ref = db.collection("ai_usage").document(uid)
    val monthKey = currentMonthKey()
    return try {
      db.runTransaction { tx ->
          val snap = tx.get(ref)
          val sameMonth = snap.getString("monthKey") == monthKey
          val next = if (sameMonth) (snap.getLong("used") ?: 0L) + 1 else 1L
          tx.set(ref, mapOf("uid" to uid, "monthKey" to monthKey, "used" to next))
          null
        }
        .await()
      ServiceResult.Success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, ref.path)
      ServiceResult.Error(friendlyFirestoreMessage(e, "Token chat gagal dicatat."))
    }
  }

  /** Mengatur ([amount] > 0) atau menghapus ([amount] null) batas belanja untuk satu periode. */
  suspend fun setLimit(uid: String, current: SpendingLimitSettings?, period: LimitPeriod, amount: Long?): ServiceResult<Unit> {
    val ref = db.collection("spending_limits").document(uid)
    val daily = if (period == LimitPeriod.DAILY) amount else current?.daily
    val weekly = if (period == LimitPeriod.WEEKLY) amount else current?.weekly
    return try {
      ref.set(
          mapOf(
            "uid" to uid,
            "daily" to daily,
            "weekly" to weekly,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      ServiceResult.Success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, ref.path)
      ServiceResult.Error(friendlyFirestoreMessage(e, "Batas belanja gagal disimpan."))
    }
  }
}
