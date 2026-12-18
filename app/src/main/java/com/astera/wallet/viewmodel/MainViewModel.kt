package com.astera.wallet.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astera.wallet.model.AppNotification
import com.astera.wallet.model.BankAccount
import com.astera.wallet.model.DestinationType
import com.astera.wallet.model.MonthlyBudget
import com.astera.wallet.model.ServiceResult
import com.astera.wallet.model.SplitDetailItem
import com.astera.wallet.model.TransactionRecord
import com.astera.wallet.model.UserDirectoryEntry
import com.astera.wallet.model.UserProfile
import com.astera.wallet.model.UserSecret
import com.astera.wallet.model.Membership
import com.astera.wallet.model.SpendingLimitSettings
import com.astera.wallet.service.AssistantService
import com.astera.wallet.service.BankService
import com.astera.wallet.service.PLUS_PRICE
import com.astera.wallet.service.isActive
import com.astera.wallet.util.LimitCheck
import com.astera.wallet.util.LimitPeriod
import com.astera.wallet.util.checkSpendingLimits
import com.astera.wallet.service.BudgetService
import com.astera.wallet.service.NotificationSettings
import com.astera.wallet.service.PinVerifyOutcome
import com.astera.wallet.service.ProfileService
import com.astera.wallet.service.TransactionService
import com.astera.wallet.service.WalletService
import com.astera.wallet.util.buildNotificationFeed
import com.astera.wallet.util.countUnreadNotifications
import com.astera.wallet.util.friendlyFirestoreMessage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.astera.wallet.util.formatAccountNumber

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>

  data class Success<T>(val data: T) : UiState<T>

  data class Error(val message: String) : UiState<Nothing>
}

sealed interface PendingOperation {
  val amount: Long
  val outOfBudget: Boolean

  data class Transfer(
    val receiverId: String,
    val receiverName: String,
    /** Nomor rekening ASTERA penerima yang sudah diformat, untuk ditampilkan. */
    val receiverAccount: String,
    override val amount: Long,
    val note: String,
    override val outOfBudget: Boolean,
  ) : PendingOperation

  /** Transfer ke rekening bank / e-wallet lain (simulasi). */
  data class ExternalTransfer(
    val destinationType: DestinationType,
    val provider: String,
    val accountNumber: String,
    val accountName: String,
    override val amount: Long,
    val note: String,
    override val outOfBudget: Boolean,
  ) : PendingOperation

  data class TopUp(
    override val amount: Long,
    val selectedBankIds: List<String>,
    val splitPreview: List<SplitDetailItem>,
    override val outOfBudget: Boolean,
  ) : PendingOperation

  /** Beli Astera Plus Rp19.000 (30 hari) dari saldo dompet. */
  data object Subscription : PendingOperation {
    override val amount: Long = PLUS_PRICE
    override val outOfBudget: Boolean = false
  }
}

sealed interface PinSubmissionState {
  data object Idle : PinSubmissionState

  data object Processing : PinSubmissionState

  data class WrongPin(val remainingAttempts: Int, val triggerId: Int) : PinSubmissionState

  data object Blocked : PinSubmissionState

  data class Error(val message: String) : PinSubmissionState
}

class MainViewModel(
  private val currentUserId: String,
  private val walletService: WalletService,
  private val transactionService: TransactionService,
  private val budgetService: BudgetService,
  private val bankService: BankService,
  private val profileService: ProfileService,
  private val assistantService: AssistantService,
) : ViewModel() {

  /** Keanggotaan Astera Plus (null = belum pernah beli). */
  val membershipState: StateFlow<Membership?> =
    assistantService
      .observeMembership(currentUserId)
      .catch { error ->
        Log.w(TAG, "Error observing membership", error)
        emit(null)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

  /** Batas belanja harian/mingguan yang diatur lewat asisten. */
  val spendingLimits: StateFlow<SpendingLimitSettings?> =
    assistantService
      .observeLimits(currentUserId)
      .catch { error ->
        Log.w(TAG, "Error observing spending limits", error)
        emit(null)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

  val profileState: StateFlow<UiState<UserProfile?>> =
    walletService
      .observeUserProfile(currentUserId)
      .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError = unwrapFirestore(error)
        if (firestoreError == null && error is CancellationException) throw error
        Log.w(TAG, "Error observing user profile", firestoreError ?: error)
        emit(UiState.Error(friendlyFirestoreMessage(firestoreError ?: error, "Gagal memuat profil.")))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val transactionsState: StateFlow<UiState<List<TransactionRecord>>> =
    transactionService
      .observeTransactions(currentUserId)
      .map<List<TransactionRecord>, UiState<List<TransactionRecord>>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError = unwrapFirestore(error)
        if (firestoreError == null && error is CancellationException) throw error
        Log.w(TAG, "Error observing transactions", firestoreError ?: error)
        emit(UiState.Error(friendlyFirestoreMessage(firestoreError ?: error, "Gagal memuat riwayat.")))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val budgetState: StateFlow<UiState<MonthlyBudget?>> =
    budgetService
      .observeBudget(currentUserId)
      .map<MonthlyBudget?, UiState<MonthlyBudget?>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError = unwrapFirestore(error)
        if (firestoreError == null && error is CancellationException) throw error
        Log.w(TAG, "Error observing budget", firestoreError ?: error)
        emit(UiState.Error(friendlyFirestoreMessage(firestoreError ?: error, "Gagal memuat anggaran.")))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val bankAccountsState: StateFlow<UiState<List<BankAccount>>> =
    bankService
      .observeBankAccounts(currentUserId)
      .map<List<BankAccount>, UiState<List<BankAccount>>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError = unwrapFirestore(error)
        if (firestoreError == null && error is CancellationException) throw error
        Log.w(TAG, "Error observing bank accounts", firestoreError ?: error)
        emit(UiState.Error(friendlyFirestoreMessage(firestoreError ?: error, "Gagal memuat rekening bank.")))
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

  val userSecret: StateFlow<UserSecret?> =
    profileService
      .observeUserSecret(currentUserId)
      .catch { emit(null) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

  val notificationSettings: StateFlow<NotificationSettings> =
    profileService
      .observeNotificationSettings()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), NotificationSettings())

  /** Daftar layar Notifikasi, disusun dari transaksi, anggaran, dan status keamanan. */
  val notificationFeed: StateFlow<List<AppNotification>> =
    combine(profileState, transactionsState, budgetState, userSecret, notificationSettings) {
        profile, transactions, budget, secret, settings ->
        buildNotificationFeed(
          currentUserId = currentUserId,
          profile = (profile as? UiState.Success)?.data,
          transactions = (transactions as? UiState.Success)?.data.orEmpty(),
          budget = (budget as? UiState.Success)?.data,
          secret = secret,
          settings = settings,
        )
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  val unreadNotificationCount: StateFlow<Int> =
    combine(notificationFeed, profileService.observeNotificationsLastSeen(currentUserId)) { feed, lastSeen ->
        countUnreadNotifications(feed, lastSeen)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0)

  private val _searchResults = MutableStateFlow<UiState<List<UserDirectoryEntry>>>(UiState.Success(emptyList()))
  val searchResults: StateFlow<UiState<List<UserDirectoryEntry>>> = _searchResults.asStateFlow()

  private val _selectedRecipient = MutableStateFlow<UserDirectoryEntry?>(null)
  val selectedRecipient: StateFlow<UserDirectoryEntry?> = _selectedRecipient.asStateFlow()

  private val _pendingOperation = MutableStateFlow<PendingOperation?>(null)
  val pendingOperation: StateFlow<PendingOperation?> = _pendingOperation.asStateFlow()

  private val _completedTransaction = MutableStateFlow<TransactionRecord?>(null)
  val completedTransaction: StateFlow<TransactionRecord?> = _completedTransaction.asStateFlow()

  private val _pinState = MutableStateFlow<PinSubmissionState>(PinSubmissionState.Idle)
  val pinState: StateFlow<PinSubmissionState> = _pinState.asStateFlow()

  private val _actionMessage = MutableStateFlow<String?>(null)
  val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

  /** Batas belanja yang akan terlewati oleh transaksi yang sedang disiapkan (layar "Melewati batas"). */
  private val _limitBreach = MutableStateFlow<LimitCheck?>(null)
  val limitBreach: StateFlow<LimitCheck?> = _limitBreach.asStateFlow()

  /** Penerima/tujuan transaksi yang dijeda, untuk ditampilkan di layar jeda dan dibatalkan. */
  private val _pausedRecipientLabel = MutableStateFlow("")
  val pausedRecipientLabel: StateFlow<String> = _pausedRecipientLabel.asStateFlow()

  /** true jika pengguna memilih "Lanjutkan satu kali" untuk transaksi yang sedang berjalan. */
  private val _limitExceptionUsed = MutableStateFlow(false)
  val limitExceptionUsed: StateFlow<Boolean> = _limitExceptionUsed.asStateFlow()

  private var wrongPinCounter = 0

  init {
    viewModelScope.launch {
      budgetService.ensureCurrentMonthReset(currentUserId)
      walletService.ensureAccountNumber(currentUserId)
      searchRecipients("")
    }
  }

  fun searchRecipients(query: String) {
    _searchResults.value = UiState.Loading
    viewModelScope.launch {
      when (val res = walletService.searchRecipients(query, currentUserId)) {
        is ServiceResult.Success -> _searchResults.value = UiState.Success(res.data)
        is ServiceResult.Error -> _searchResults.value = UiState.Error(res.message)
      }
    }
  }

  fun selectRecipient(entry: UserDirectoryEntry?) {
    _selectedRecipient.value = entry
  }

  fun selectRecipientByQrUid(
    uid: String,
    onSuccess: (UserDirectoryEntry) -> Unit,
    onError: (String) -> Unit,
  ) {
    if (uid == currentUserId) {
      onError("Tidak dapat mentransfer ke QR akun sendiri.")
      return
    }
    viewModelScope.launch {
      when (val res = walletService.getRecipientByUid(uid)) {
        is ServiceResult.Success -> {
          val entry = res.data
          if (entry != null) {
            _selectedRecipient.value = entry
            onSuccess(entry)
          } else {
            onError("Pengguna QR tidak ditemukan di ASTERA.")
          }
        }
        is ServiceResult.Error -> onError(res.message)
      }
    }
  }

  /**
   * Cek batas belanja untuk transaksi yang baru disiapkan. Mengembalikan true jika transaksi dijeda
   * (pemanggil membuka layar "Melewati batas belanja" alih-alih Konfirmasi).
   */
  private fun pauseIfOverLimit(amount: Long, recipientLabel: String): Boolean {
    val transactions = (transactionsState.value as? UiState.Success)?.data.orEmpty()
    val breach = checkSpendingLimits(currentUserId, transactions, spendingLimits.value, amount)
    _limitBreach.value = breach
    _limitExceptionUsed.value = false
    _pausedRecipientLabel.value = recipientLabel
    return breach != null
  }

  /** "Lanjutkan satu kali": transaksi ini boleh melewati batas, batas tetap aktif. */
  fun allowLimitOnce() {
    _limitExceptionUsed.value = true
    _limitBreach.value = null
  }

  /** "Pertahankan batas": transaksi dibatalkan, tidak ada saldo yang terpotong. */
  fun keepLimitAndCancel() {
    _pendingOperation.value = null
    _limitBreach.value = null
    _limitExceptionUsed.value = false
  }

  fun prepareTransfer(
    recipient: UserDirectoryEntry,
    amount: Long,
    note: String,
  ): Boolean {
    val budget = (budgetState.value as? UiState.Success)?.data
    val overBudget =
      budget != null && budget.monthlyLimit > 0L && (budget.spentThisMonth + amount > budget.monthlyLimit)
    _pendingOperation.value =
      PendingOperation.Transfer(
        receiverId = recipient.uid,
        receiverName = recipient.name,
        receiverAccount = formatAccountNumber(recipient.accountNumber).ifBlank { "Dompet ASTERA" },
        amount = amount,
        note = note.trim(),
        outOfBudget = overBudget,
      )
    _pinState.value = PinSubmissionState.Idle
    return pauseIfOverLimit(amount, recipient.name)
  }

  /** @return true jika transaksi dijeda karena melewati batas belanja. */
  fun prepareExternalTransfer(
    destinationType: DestinationType,
    provider: String,
    accountNumber: String,
    accountName: String,
    amount: Long,
    note: String,
  ): Boolean {
    _pendingOperation.value =
      PendingOperation.ExternalTransfer(
        destinationType = destinationType,
        provider = provider,
        accountNumber = accountNumber.filter { it.isDigit() },
        accountName = accountName.trim(),
        amount = amount,
        note = note.trim(),
        outOfBudget = isOverBudget(amount),
      )
    _pinState.value = PinSubmissionState.Idle
    return pauseIfOverLimit(amount, "${accountName.trim()} • $provider")
  }

  /**
   * Menyiapkan pembelian Astera Plus. Mengembalikan pesan error jika belum bisa dibeli
   * (saldo kurang atau Plus masih aktif), atau null jika siap ke Konfirmasi.
   */
  fun prepareSubscription(): String? {
    val balance = (profileState.value as? UiState.Success)?.data?.balance ?: 0L
    if (membershipState.value.isActive()) return "Astera Plus kamu masih aktif."
    if (balance < PLUS_PRICE) return TransactionService.INSUFFICIENT_BALANCE
    _pendingOperation.value = PendingOperation.Subscription
    _limitBreach.value = null
    _limitExceptionUsed.value = false
    _pinState.value = PinSubmissionState.Idle
    return null
  }

  private fun isOverBudget(amount: Long): Boolean {
    val budget = (budgetState.value as? UiState.Success)?.data
    return budget != null && budget.monthlyLimit > 0L && (budget.spentThisMonth + amount > budget.monthlyLimit)
  }

  fun prepareTopUp(
    amount: Long,
    selectedBankIds: List<String>,
    splitPreview: List<SplitDetailItem>,
  ) {
    // Top up bukan pengeluaran, jadi tidak pernah dianggap melebihi anggaran.
    _pendingOperation.value =
      PendingOperation.TopUp(
        amount = amount,
        selectedBankIds = selectedBankIds,
        splitPreview = splitPreview,
        outOfBudget = false,
      )
    _pinState.value = PinSubmissionState.Idle
  }

  fun resetPinState() {
    _pinState.value =
      if (userSecret.value?.blocked == true) PinSubmissionState.Blocked else PinSubmissionState.Idle
  }

  fun verifyAppUnlockPin(pin: String, onResult: (String?) -> Unit) {
    viewModelScope.launch {
      when (val res = profileService.verifyPin(currentUserId, pin)) {
        is ServiceResult.Error -> onResult(res.message)
        is ServiceResult.Success -> when (val outcome = res.data) {
          PinVerifyOutcome.Verified -> onResult(null)
          is PinVerifyOutcome.WrongPin -> onResult("PIN salah. Sisa percobaan: ${outcome.remainingAttempts}.")
          PinVerifyOutcome.Blocked -> onResult("Akun diblokir setelah 3 kali salah PIN. Hubungi petugas ASTERA.")
        }
      }
    }
  }

  fun submitPin(pin: String, onSuccess: () -> Unit) {
    val operation = _pendingOperation.value
    if (operation == null) {
      _pinState.value = PinSubmissionState.Error("Data transaksi tidak ditemukan.")
      return
    }
    if (_pinState.value is PinSubmissionState.Processing) return

    _pinState.value = PinSubmissionState.Processing
    viewModelScope.launch {
      when (val pinRes = profileService.verifyPin(currentUserId, pin)) {
        is ServiceResult.Error -> {
          _pinState.value = PinSubmissionState.Error(pinRes.message)
        }
        is ServiceResult.Success -> {
          when (val outcome = pinRes.data) {
            PinVerifyOutcome.Blocked -> _pinState.value = PinSubmissionState.Blocked
            is PinVerifyOutcome.WrongPin -> {
              wrongPinCounter++
              _pinState.value = PinSubmissionState.WrongPin(outcome.remainingAttempts, wrongPinCounter)
            }
            PinVerifyOutcome.Verified -> {
              val senderName = (profileState.value as? UiState.Success)?.data?.name ?: "Nasabah ASTERA"
              val txRes =
                when (operation) {
                  is PendingOperation.Transfer ->
                    transactionService.executeTransfer(
                      senderId = currentUserId,
                      senderName = senderName,
                      receiverId = operation.receiverId,
                      receiverName = operation.receiverName,
                      amount = operation.amount,
                      note = operation.note,
                      outOfBudget = operation.outOfBudget,
                    )
                  is PendingOperation.ExternalTransfer ->
                    transactionService.executeExternalTransfer(
                      senderId = currentUserId,
                      senderName = senderName,
                      destinationType = operation.destinationType,
                      provider = operation.provider,
                      accountNumber = operation.accountNumber,
                      accountName = operation.accountName,
                      amount = operation.amount,
                      note = operation.note,
                      outOfBudget = operation.outOfBudget,
                    )
                  is PendingOperation.TopUp ->
                    transactionService.executeTopUp(
                      uid = currentUserId,
                      userName = senderName,
                      amount = operation.amount,
                      selectedBankIds = operation.selectedBankIds,
                      outOfBudget = operation.outOfBudget,
                    )
                  PendingOperation.Subscription ->
                    transactionService.executeSubscription(uid = currentUserId, userName = senderName)
                }
              when (txRes) {
                is ServiceResult.Success -> {
                  _completedTransaction.value = txRes.data
                  _pendingOperation.value = null
                  _pinState.value = PinSubmissionState.Idle
                  onSuccess()
                }
                is ServiceResult.Error -> {
                  _pinState.value = PinSubmissionState.Error(txRes.message)
                }
              }
            }
          }
        }
      }
    }
  }

  fun updateMonthlyLimit(limit: Long, onDone: () -> Unit) {
    viewModelScope.launch {
      when (val res = budgetService.updateMonthlyLimit(currentUserId, limit)) {
        is ServiceResult.Success -> {
          _actionMessage.value = "Anggaran bulanan berhasil disimpan."
          onDone()
        }
        is ServiceResult.Error -> _actionMessage.value = res.message
      }
    }
  }

  /** Mengatur ([amount] > 0) atau menghapus ([amount] null) batas belanja. */
  fun setSpendingLimit(period: LimitPeriod, amount: Long?, onDone: (Boolean) -> Unit) {
    viewModelScope.launch {
      when (val res = assistantService.setLimit(currentUserId, spendingLimits.value, period, amount)) {
        is ServiceResult.Success -> onDone(true)
        is ServiceResult.Error -> {
          _actionMessage.value = res.message
          onDone(false)
        }
      }
    }
  }

  fun updateName(newName: String, onDone: () -> Unit) {
    viewModelScope.launch {
      when (val res = profileService.updateName(currentUserId, newName)) {
        is ServiceResult.Success -> {
          _actionMessage.value = "Nama berhasil diperbarui."
          onDone()
        }
        is ServiceResult.Error -> _actionMessage.value = res.message
      }
    }
  }

  fun updatePhotoUri(uriString: String) {
    viewModelScope.launch {
      when (val res = profileService.updatePhotoUri(currentUserId, uriString)) {
        is ServiceResult.Success -> _actionMessage.value = "Foto profil berhasil diperbarui."
        is ServiceResult.Error -> _actionMessage.value = res.message
      }
    }
  }

  fun changePin(oldPin: String, newPin: String, onDone: () -> Unit) {
    viewModelScope.launch {
      when (val res = profileService.changePin(currentUserId, oldPin, newPin)) {
        is ServiceResult.Success -> {
          _actionMessage.value = "PIN transaksi berhasil diubah."
          onDone()
        }
        is ServiceResult.Error -> _actionMessage.value = res.message
      }
    }
  }

  fun updateNotificationSettings(tx: Boolean, budget: Boolean, sec: Boolean) {
    viewModelScope.launch {
      when (val res = profileService.updateNotificationSetting(currentUserId, tx, budget, sec)) {
        is ServiceResult.Success -> _actionMessage.value = "Pengaturan notifikasi disimpan."
        is ServiceResult.Error -> _actionMessage.value = res.message
      }
    }
  }

  fun formatPinError(state: PinSubmissionState, nowMs: Long): String? =
    when (state) {
      is PinSubmissionState.WrongPin -> "PIN salah. Sisa percobaan: ${state.remainingAttempts}"
      PinSubmissionState.Blocked -> "Akun diblokir. Hubungi petugas ASTERA untuk membuka blokir."
      is PinSubmissionState.Error -> state.message
      else -> null
    }

  fun markNotificationsSeen() {
    viewModelScope.launch { profileService.markNotificationsSeen(currentUserId) }
  }

  /** Pesan singkat (snackbar) dari layar mana pun. */
  fun showMessage(message: String) {
    _actionMessage.value = message
  }

  fun clearActionMessage() {
    _actionMessage.value = null
  }

  private fun unwrapFirestore(error: Throwable): FirebaseFirestoreException? =
    generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()

  private companion object {
    const val TAG = "MainViewModel"
  }
}
