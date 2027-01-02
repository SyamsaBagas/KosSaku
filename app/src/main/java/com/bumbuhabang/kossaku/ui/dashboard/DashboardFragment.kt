package com.bumbuhabang.kossaku.ui.dashboard

import android.Manifest
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.IdRes
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.transition.TransitionManager
import coil.dispose
import coil.load
import com.bumbuhabang.kossaku.KosSakuApp
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.repository.KosSakuRepository
import com.bumbuhabang.kossaku.data.model.CycleType
import com.bumbuhabang.kossaku.data.model.FinancialStatus
import com.bumbuhabang.kossaku.data.model.LeftoverChoice
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.data.model.UserPersonaType
import com.bumbuhabang.kossaku.databinding.DialogAddTransactionBinding
import com.bumbuhabang.kossaku.databinding.DialogSettingsBinding
import com.bumbuhabang.kossaku.databinding.DialogSetupBudgetBinding
import com.bumbuhabang.kossaku.databinding.DialogTransactionDetailBinding
import com.bumbuhabang.kossaku.databinding.FragmentDashboardBinding
import com.bumbuhabang.kossaku.ui.PageTransitionNavigator
import com.bumbuhabang.kossaku.ui.UiDraftViewModel
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.ui.auth.AuthActivity
import com.bumbuhabang.kossaku.ui.KosSakuDialog
import com.bumbuhabang.kossaku.ui.brankas.BrankasEmergencyDialog
import com.bumbuhabang.kossaku.ui.transaction.TransactionAdapter
import com.bumbuhabang.kossaku.util.AppPreferences
import com.bumbuhabang.kossaku.util.BudgetCalculator
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.bumbuhabang.kossaku.util.DateUtils
import com.bumbuhabang.kossaku.util.ImageStorageHelper
import com.bumbuhabang.kossaku.util.ReminderScheduler
import com.bumbuhabang.kossaku.util.ReportExporter
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DashboardFragment : Fragment() {

    private var _binding: FragmentDashboardBinding? = null
    private val binding get() = _binding!!
    private val viewModel: DashboardViewModel by activityViewModels()
    private val uiDraftViewModel: UiDraftViewModel by activityViewModels()

    private var pendingCameraFile: File? = null
    private var pendingDetailTxId: Long? = null
    private var onPhotoSelectedCallback: ((String) -> Unit)? = null
    private var pendingReminderSchedule: Pair<Int, Int>? = null

    private var allTransactionsCache: List<Transaction> = emptyList()
    private var isBalanceMasked: Boolean = false
    private var leftoverDialog: android.app.Dialog? = null
    private var activeDialog: android.app.Dialog? = null
    private var captureActiveDialogDraft: (() -> Unit)? = null
    private var isDismissingForConfigChange: Boolean = false

    private val requestReminderNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingReminderSchedule
        pendingReminderSchedule = null
        if (!isAdded) return@registerForActivityResult
        if (granted && pending != null) {
            applyDailyReminder(pending.first, pending.second)
        } else if (!granted) {
            Toast.makeText(
                requireContext(),
                "Izin notifikasi diperlukan agar pengingat harian dapat muncul",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val appContext = requireContext().applicationContext
            viewLifecycleOwner.lifecycleScope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    ImageStorageHelper.saveFromUri(appContext, uri)
                }
                if (savedPath != null) {
                    deliverSelectedPhoto(savedPath)
                } else if (isAdded) {
                    Toast.makeText(requireContext(), "Gagal memuat gambar", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val tempFile = pendingCameraFile
        pendingCameraFile = null
        if (success && tempFile != null) {
            val appContext = requireContext().applicationContext
            viewLifecycleOwner.lifecycleScope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    ImageStorageHelper.saveFromFile(appContext, tempFile)
                }
                if (savedPath != null) {
                    deliverSelectedPhoto(savedPath)
                } else if (isAdded) {
                    Toast.makeText(requireContext(), "Gagal menyimpan foto kamera", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            tempFile?.delete()
        }
    }

    private fun deliverSelectedPhoto(savedPath: String) {
        val callback = onPhotoSelectedCallback
        if (callback != null) {
            callback.invoke(savedPath)
            return
        }
        val txId = pendingDetailTxId
        pendingDetailTxId = null
        if (txId != null) {
            viewModel.attachPhotoToTransaction(txId, savedPath)
            if (isAdded) {
                Toast.makeText(requireContext(), "Foto detail ditambahkan", Toast.LENGTH_SHORT).show()
            }
        } else if (isAdded) {
            showAddTransactionDialog(editing = null, initialImagePath = savedPath)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(KEY_PENDING_CAMERA_PATH)?.let { path ->
            pendingCameraFile = File(path)
        }
        if (savedInstanceState?.containsKey(KEY_PENDING_DETAIL_TX_ID) == true) {
            val txId = savedInstanceState.getLong(KEY_PENDING_DETAIL_TX_ID, -1L)
            pendingDetailTxId = txId.takeIf { it > 0L }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingCameraFile?.absolutePath?.let { outState.putString(KEY_PENDING_CAMERA_PATH, it) }
        pendingDetailTxId?.let { outState.putLong(KEY_PENDING_DETAIL_TX_ID, it) }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val prefs = requireContext().getSharedPreferences(PREFS_DASHBOARD_UI, Context.MODE_PRIVATE)
        isBalanceMasked = prefs.getBoolean(KEY_BALANCE_MASKED, false)

        setupWalletScrollDots()
        renderProfileHeader()
        updateReminderIconState()
        updateBalanceVisibilityIcon()
        setupInteractiveAnimations()
        observeData()
        setupClickListeners()
        view.post { restorePendingDashboardDialog() }
    }

    private fun setupInteractiveAnimations() {
        UiMotion.attachPressBounce(
            binding.cardStatusHero,
            binding.btnHeroSetupCta,
            binding.tvQuickEditBudget,
            binding.pillHeroStatus,
            binding.pillTopAllowance,
            binding.pillHeroDailyAllowance,
            binding.pillHeroAccount,
            binding.cardPortfolioBrankas,
            binding.cardDashedCycleInfo,
            binding.btnQuickAddIncome,
            binding.btnQuickAddExpense,
            binding.tileActionMenu,
            binding.tileActionBrankas,
            binding.tileActionTarget,
            binding.tileActionBudget,
            binding.tileActionReport,
            binding.tileActionMore,
            binding.btnHeaderReminderGroup,
            binding.layoutProfileGreeting,
            binding.rowOnboardStep1,
            binding.rowOnboardStep2,
            binding.rowOnboardStep3,
            binding.btnUseEmergencyBrankas
        )
    }

    private fun renderProfileHeader() {
        val ctx = requireContext()
        val name = AppPreferences.getProfileName(ctx)
        val note = AppPreferences.getProfileNote(ctx)
        val photoPath = AppPreferences.getProfilePhotoPath(ctx)
        binding.tvProfileName.text = name
        if (note.isNotBlank()) {
            binding.tvProfileNote.text = "• $note"
            binding.tvProfileNote.visibility = View.VISIBLE
        } else {
            binding.tvProfileNote.visibility = View.GONE
        }

        val isLoggedIn = AppPreferences.isLoggedIn(ctx)
        binding.pillHeroAccount.visibility = if (isLoggedIn) View.GONE else View.VISIBLE

        val isRemotePhoto = photoPath?.startsWith("http", ignoreCase = true) == true
        val photoFile = if (!isRemotePhoto) photoPath?.let { File(it) }?.takeIf { it.exists() } else null
        if (isRemotePhoto || photoFile != null) {
            binding.ivHeaderAvatarPlaceholder.visibility = View.GONE
            binding.ivHeaderAvatarPhoto.visibility = View.VISIBLE
            binding.ivHeaderAvatarPhoto.load(if (isRemotePhoto) photoPath else photoFile) {
                crossfade(true)
            }
        } else {
            binding.ivHeaderAvatarPhoto.dispose()
            binding.ivHeaderAvatarPhoto.visibility = View.GONE
            binding.ivHeaderAvatarPlaceholder.visibility = View.VISIBLE
        }
    }

    private fun setupWalletScrollDots() {
        binding.scrollWalletCards.setOnScrollChangeListener { v, scrollX, _, _, _ ->
            val maxScroll = (binding.scrollWalletCards.getChildAt(0)?.width ?: 0) - v.width
            val activeIndex = when {
                maxScroll <= 0 || scrollX < maxScroll / 3 -> 0
                scrollX < (maxScroll * 2) / 3 -> 1
                else -> 2
            }
            binding.dotWallet1.setBackgroundResource(
                if (activeIndex == 0) R.drawable.bg_dot_active else R.drawable.bg_dot_inactive
            )
            binding.dotWallet2.setBackgroundResource(
                if (activeIndex == 1) R.drawable.bg_dot_active else R.drawable.bg_dot_inactive
            )
            binding.dotWallet3.setBackgroundResource(
                if (activeIndex == 2) R.drawable.bg_dot_active else R.drawable.bg_dot_inactive
            )
        }
    }

    private fun toggleBalanceMasked() {
        isBalanceMasked = !isBalanceMasked
        requireContext().getSharedPreferences(PREFS_DASHBOARD_UI, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BALANCE_MASKED, isBalanceMasked)
            .apply()
        updateBalanceVisibilityIcon()
        UiMotion.popIcon(binding.btnToggleBalanceVisibility)
        renderSisaUangText()
        updateTodayAllowanceCard(viewModel.remainingToday.value ?: 0.0)
    }

    private fun updateBalanceVisibilityIcon() {
        binding.btnToggleBalanceVisibility.setImageResource(
            if (isBalanceMasked) R.drawable.ic_eye_off else R.drawable.ic_eye_open
        )
    }

    private fun renderSisaUangText() {
        if (isBalanceMasked) {
            UiMotion.resetCurrencyTracking(binding.tvSisaUang)
            binding.tvSisaUang.text = "Rp********"
        } else if (viewModel.latestBudget.value != null) {
            UiMotion.animateCurrencyText(binding.tvSisaUang, viewModel.sisaUang.value ?: 0.0)
        } else {
            UiMotion.resetCurrencyTracking(binding.tvSisaUang)
            binding.tvSisaUang.text = "Rp 0"
        }
    }

    private fun updateReminderIconState() {
        val enabled = ReminderScheduler.isEnabled(requireContext())
        val tintColor = ContextCompat.getColor(
            requireContext(),
            if (enabled) R.color.ks_sun else R.color.white
        )
        ImageViewCompat.setImageTintList(binding.btnDailyReminder, ColorStateList.valueOf(tintColor))
        binding.viewReminderDot.visibility = if (enabled) View.VISIBLE else View.GONE
    }

    private fun renderOnboardingGuide() {
        val ctx = context ?: return
        val dismissed = AppPreferences.isOnboardingDismissed(ctx)
        val hasBudget = viewModel.latestBudget.value != null
        val hasTx = allTransactionsCache.isNotEmpty()

        if (dismissed || (hasBudget && hasTx)) {
            if (binding.cardOnboardingGuide.visibility == View.VISIBLE && binding.root.isLaidOut) {
                TransitionManager.beginDelayedTransition(binding.layoutModeTransaksi)
            }
            binding.cardOnboardingGuide.visibility = View.GONE
            return
        }

        binding.cardOnboardingGuide.visibility = View.VISIBLE
        val doneCount = (if (hasBudget) 1 else 0) + (if (hasTx) 1 else 0)
        binding.tvOnboardingProgress.text = "$doneCount/2 langkah utama selesai"

        if (hasBudget) {
            binding.tvStep1Badge.text = "✓"
            binding.tvStep1Badge.setBackgroundResource(R.drawable.bg_round_button)
            binding.tvStep1Badge.setTextColor(ContextCompat.getColor(ctx, R.color.white))
            binding.tvStep1Sub.text = "Uang saku & siklus sudah diatur"
            binding.tvStep1Action.text = "Ubah ›"
        } else {
            binding.tvStep1Badge.text = "1"
            binding.tvStep1Badge.setBackgroundResource(R.drawable.bg_wondr_promo_lime_pill)
            binding.tvStep1Badge.setTextColor(ContextCompat.getColor(ctx, R.color.ks_on_sun))
            binding.tvStep1Sub.text = "Ketuk di sini agar jatah harianmu otomatis dihitung"
            binding.tvStep1Action.text = "Mulai ›"
        }

        if (hasTx) {
            binding.tvStep2Badge.text = "✓"
            binding.tvStep2Badge.setBackgroundResource(R.drawable.bg_round_button)
            binding.tvStep2Badge.setTextColor(ContextCompat.getColor(ctx, R.color.white))
            binding.tvStep2Sub.text = "Transaksi pertamamu sudah tercatat"
            binding.tvStep2Action.text = "Tambah ›"
        } else {
            binding.tvStep2Badge.text = "2"
            binding.tvStep2Badge.setBackgroundResource(
                if (hasBudget) R.drawable.bg_wondr_promo_lime_pill else R.drawable.bg_wondr_circle_icon
            )
            binding.tvStep2Badge.setTextColor(
                ContextCompat.getColor(ctx, if (hasBudget) R.color.ks_on_sun else R.color.on_surface)
            )
            binding.tvStep2Sub.text = "Catat makan/jajan atau pemasukan tambahan"
            binding.tvStep2Action.text = "Catat ›"
        }
    }

    private fun confirmDeleteTransaction(transaction: Transaction, onDeleted: (() -> Unit)? = null) {
        val typeLabel = if (transaction.isExpense) "Pengeluaran" else "Pemasukan"
        KosSakuDialog.showConfirm(
            context = requireContext(),
            title = "Hapus $typeLabel?",
            message = "Catatan transaksi ini akan dihapus permanen dan saldo saku akan disesuaikan otomatis.",
            iconRes = R.drawable.ic_delete,
            tone = KosSakuDialog.Tone.DANGER,
            highlightLabel = transaction.description,
            highlightValue = CurrencyFormatter.format(transaction.amount),
            positiveText = getString(R.string.hapus),
            onPositive = {
                viewModel.deleteTransaction(transaction)
                onDeleted?.invoke()
                Toast.makeText(requireContext(), "$typeLabel dihapus", Toast.LENGTH_SHORT).show()
            },
            negativeText = getString(R.string.batal)
        )
    }

    private fun launchCameraCapture() {
        try {
            val tempFile = ImageStorageHelper.createTempCameraFile(requireContext())
            pendingCameraFile = tempFile
            val uri = ImageStorageHelper.getUriForFile(requireContext(), tempFile)
            takePictureLauncher.launch(uri)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), "Aplikasi kamera tidak ditemukan", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(requireContext(), "Tidak dapat membuka kamera", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchGalleryPicker() {
        pickPhotoLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun observeData() {
        viewModel.currentUser.observe(viewLifecycleOwner) { user ->
            if (user != null) {
                AppPreferences.syncSessionFromUser(requireContext(), user)
                renderProfileHeader()
            }
        }

        viewModel.latestBudget.observe(viewLifecycleOwner) { budget ->
            if (budget != null) {
                UiMotion.stopGentlePulse(binding.btnHeroSetupCta)
                binding.btnHeroSetupCta.visibility = View.GONE
                UiMotion.animateCurrencyText(binding.tvBrankasInfo, budget.brankasAmount)
                binding.tvSpentCycleLabel.text = CycleType.expensePeriodTitle(budget.cycleType)

                val cycleLabel = CycleType.label(budget.cycleType, budget.cycleIntervalDays)
                val nextDateStr = DateUtils.formatDate(budget.nextPayday)
                binding.tvCycleInfoBadge.text = "$cycleLabel • Kirim $nextDateStr"

                viewModel.calculateFinancials(budget)
            } else {
                viewModel.clearCalculatedStateForEmptyBudget()
                binding.cardWarningBanner.visibility = View.GONE
                binding.btnUseEmergencyBrankas.visibility = View.GONE
                binding.layoutStatusCard.setBackgroundResource(R.drawable.bg_ks_dompet_hero)
                binding.tvStatusLabel.text = "Atur dompet saku"
                binding.tvStatusLabel.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.white)
                )
                binding.tvCycleInfoBadge.text = "Ketuk untuk atur saku"
                binding.tvEstimasiBertahan.text = "Belum diatur"
                binding.tvStatusAdvice.text = getString(R.string.belum_atur_budget)
                renderSisaUangText()
                UiMotion.resetCurrencyTracking(binding.tvJatahHarian)
                UiMotion.resetCurrencyTracking(binding.tvHeroSurplus)
                UiMotion.resetCurrencyTracking(binding.tvBrankasInfo)
                binding.tvJatahHarian.text = "Rp 0"
                binding.tvHariKiriman.text = "Atur saku"
                updateTodayAllowanceCard(0.0)
                binding.tvBrankasInfo.text = "Rp 0"
                binding.tvSpentCycleLabel.text = getString(R.string.total_pengeluaran)
                binding.btnHeroSetupCta.visibility = View.VISIBLE
                binding.btnHeroSetupCta.post {
                    if (_binding != null && viewModel.latestBudget.value == null) {
                        UiMotion.startGentlePulse(binding.btnHeroSetupCta)
                    }
                }
            }
            renderOnboardingGuide()
            renderIncomeCycleInfo(viewModel.incomeCycle.value ?: 0.0)
        }

        viewModel.sisaUang.observe(viewLifecycleOwner) {
            if (viewModel.latestBudget.value != null) {
                renderSisaUangText()
                updateWarningAndBrankasBanner()
            }
        }

        viewModel.liveTotalMoney.observe(viewLifecycleOwner) { }

        viewModel.jatahHarian.observe(viewLifecycleOwner) {
            if (viewModel.latestBudget.value != null) {
                UiMotion.animateCurrencyText(binding.tvJatahHarian, it)
            }
        }

        viewModel.sisaHariKiriman.observe(viewLifecycleOwner) {
            if (viewModel.latestBudget.value != null) {
                binding.tvHariKiriman.text = "$it hari lagi"
            }
        }

        viewModel.estimasiBertahan.observe(viewLifecycleOwner) { days ->
            if (viewModel.latestBudget.value != null) {
                binding.tvEstimasiBertahan.text = if (days > 0) {
                    "Cukup untuk $days hari lagi"
                } else {
                    "Uang harian telah habis"
                }
            }
        }

        viewModel.spentToday.observe(viewLifecycleOwner) {
            updateTodayAllowanceCard(viewModel.remainingToday.value ?: 0.0)
        }

        viewModel.remainingToday.observe(viewLifecycleOwner) { remaining ->
            updateTodayAllowanceCard(remaining)
            if (viewModel.latestBudget.value != null) {
                updateWarningAndBrankasBanner()
            }
        }

        viewModel.spentMonth.observe(viewLifecycleOwner) {
            UiMotion.animateCurrencyText(binding.tvSpentMonth, it)
        }

        viewModel.incomeCycle.observe(viewLifecycleOwner) { income ->
            renderIncomeCycleInfo(income)
        }

        viewModel.status.observe(viewLifecycleOwner) { status ->
            if (viewModel.latestBudget.value != null) {
                updateStatusCard(status)
            }
        }

        viewModel.allTransactions.observe(viewLifecycleOwner) { transactions ->
            allTransactionsCache = transactions
            renderOnboardingGuide()
            viewModel.latestBudget.value?.let { viewModel.calculateFinancials(it) }
            restorePendingDashboardDialog()
        }

        viewModel.activeTargets.observe(viewLifecycleOwner) { }

        viewModel.pendingLeftover.observe(viewLifecycleOwner) { offer ->
            if (offer == null) {
                leftoverDialog?.dismiss()
                leftoverDialog = null
            } else if (leftoverDialog?.isShowing != true) {
                showLeftoverDialog(offer)
            }
        }
    }

    private fun showLeftoverDialog(offer: LeftoverOffer) {
        val amountText = CurrencyFormatter.format(offer.amount)
        val targets = viewModel.activeTargets.value.orEmpty()

        val options = mutableListOf(
            KosSakuDialog.PickerOption(
                title = "Tambah ke Jatah Hari Ini",
                subtitle = "Langsung tambah batas belanja hari ini",
                badgeText = "+$amountText",
                iconRes = R.drawable.ic_add,
                tone = KosSakuDialog.Tone.PRIMARY,
                onClick = {
                    leftoverDialog = null
                    viewModel.applyLeftoverChoice(offer, LeftoverChoice.CARRY_TO_NEXT_DAY)
                    Toast.makeText(requireContext(), "$amountText ditambahkan ke jatah hari ini", Toast.LENGTH_SHORT).show()
                }
            ),
            KosSakuDialog.PickerOption(
                title = "Bagi Rata Sisa Siklus",
                subtitle = "Untuk ${offer.daysRemaining} hari tersisa",
                badgeText = "+${CurrencyFormatter.format(offer.perDayIfSpread)}/hr",
                iconRes = R.drawable.ic_calendar,
                tone = KosSakuDialog.Tone.INFO,
                onClick = {
                    leftoverDialog = null
                    viewModel.applyLeftoverChoice(offer, LeftoverChoice.SPREAD_EVENLY)
                    Toast.makeText(requireContext(), "$amountText dibagi rata ke ${offer.daysRemaining} hari", Toast.LENGTH_SHORT).show()
                }
            ),
            KosSakuDialog.PickerOption(
                title = "Amankan ke Brankas",
                subtitle = "Simpan ke dana cadangan terkunci",
                iconRes = R.drawable.ic_brankas,
                tone = KosSakuDialog.Tone.WARNING,
                onClick = {
                    leftoverDialog = null
                    viewModel.applyLeftoverChoice(offer, LeftoverChoice.TO_BRANKAS)
                    Toast.makeText(requireContext(), "$amountText disimpan ke Brankas", Toast.LENGTH_SHORT).show()
                }
            )
        )
        if (targets.isNotEmpty()) {
            options += KosSakuDialog.PickerOption(
                title = "Simpan ke Kantong Saku",
                subtitle = "Pilih salah satu kantong tujuanmu",
                iconRes = R.drawable.ic_target,
                tone = KosSakuDialog.Tone.PRIMARY,
                onClick = {
                    leftoverDialog = null
                    showLeftoverTargetPicker(offer, targets)
                }
            )
        }

        leftoverDialog?.dismiss()
        leftoverDialog = KosSakuDialog.showPicker(
            context = requireContext(),
            title = "Sisa Jatah Kemarin $amountText",
            subtitle = "Mantap! Pilih mau dialokasikan ke mana sisa jatahmu",
            headerIconRes = R.drawable.ic_income_in,
            headerTone = KosSakuDialog.Tone.PRIMARY,
            options = options,
            footerButtonText = "Nanti saja",
            onFooterClick = {
                leftoverDialog = null
                viewModel.deferLeftover(offer)
            },
            cancelable = false
        )
    }

    private fun showLeftoverTargetPicker(offer: LeftoverOffer, targets: List<SavingsTarget>) {
        val options = targets.map { target ->
            val progressText = if (target.targetAmount > 0.0) {
                "${CurrencyFormatter.format(target.savedAmount)} / ${CurrencyFormatter.format(target.targetAmount)}"
            } else {
                "Saldo ${CurrencyFormatter.format(target.savedAmount)}"
            }
            KosSakuDialog.PickerOption(
                title = target.name,
                subtitle = progressText,
                iconRes = R.drawable.ic_wallet,
                tone = KosSakuDialog.Tone.PRIMARY,
                onClick = {
                    leftoverDialog = null
                    viewModel.applyLeftoverChoice(offer, LeftoverChoice.TO_TARGET, target)
                    Toast.makeText(
                        requireContext(),
                        "${CurrencyFormatter.format(offer.amount)} disimpan ke ${target.name}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }
        leftoverDialog = KosSakuDialog.showPicker(
            context = requireContext(),
            title = "Pilih Kantong Tujuan",
            subtitle = "Simpan sisa jatah ${CurrencyFormatter.format(offer.amount)} ke kantong",
            headerIconRes = R.drawable.ic_target,
            options = options,
            footerButtonText = "Kembali",
            onFooterClick = {
                leftoverDialog = null
                showLeftoverDialog(offer)
            },
            cancelable = false
        )
    }

    private fun renderIncomeCycleInfo(income: Double) {
        if (income > 0.0) {
            binding.tvIncomeCycleInfo.visibility = View.VISIBLE
            binding.tvIncomeCycleInfo.text = "Pemasukan siklus ini: +${CurrencyFormatter.format(income)}"
            binding.tvIncomeCycleInfo.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.income_green)
            )
        } else if (viewModel.latestBudget.value != null) {
            binding.tvIncomeCycleInfo.visibility = View.VISIBLE
            binding.tvIncomeCycleInfo.text = "Ada pemasukan tambahan? Ketuk + Pemasukan"
            binding.tvIncomeCycleInfo.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.text_secondary)
            )
        } else {
            binding.tvIncomeCycleInfo.visibility = View.GONE
        }
    }

    private fun updateTodayAllowanceCard(remaining: Double) {
        if (isBalanceMasked) {
            UiMotion.resetCurrencyTracking(binding.tvHeroSurplus)
            binding.tvHeroSurplus.text = "Rp********"
            return
        }
        if (viewModel.latestBudget.value == null) {
            UiMotion.resetCurrencyTracking(binding.tvHeroSurplus)
            binding.tvHeroSurplus.text = "Rp 0"
            return
        }
        UiMotion.animateCurrencyText(binding.tvHeroSurplus, remaining)
    }

    private fun updateStatusCard(status: FinancialStatus) {
        binding.tvStatusLabel.text = when (status) {
            FinancialStatus.SULTAN -> "Kondisi Aman"
            FinancialStatus.WASPADA -> "Waspada jatah ketat!"
            FinancialStatus.DARURAT -> "Mode darurat!"
        }
        binding.tvStatusAdvice.text = status.advice

        val bgRes = when (status) {
            FinancialStatus.SULTAN -> R.drawable.bg_ks_dompet_hero
            FinancialStatus.WASPADA -> R.drawable.bg_ks_dompet_hero_waspada
            FinancialStatus.DARURAT -> R.drawable.bg_ks_dompet_hero_darurat
        }
        binding.layoutStatusCard.setBackgroundResource(bgRes)
        binding.tvStatusLabel.setTextColor(ContextCompat.getColor(requireContext(), R.color.white))

        when (status) {
            FinancialStatus.SULTAN -> {
                binding.cardWarningBanner.visibility = View.GONE
            }
            FinancialStatus.WASPADA -> {
                binding.cardWarningBanner.visibility = View.VISIBLE
                binding.tvWarningText.text = "Jatah harian mulai ketat. Cek rekomendasi menu hemat."
            }
            FinancialStatus.DARURAT -> {
                binding.cardWarningBanner.visibility = View.VISIBLE
                binding.tvWarningText.text = "Status darurat. Prioritaskan menu hemat dan tahan belanja tambahan."
            }
        }
        updateWarningAndBrankasBanner()
    }

    private fun updateWarningAndBrankasBanner() {
        val budget = viewModel.latestBudget.value
        if (budget == null) {
            binding.cardWarningBanner.visibility = View.GONE
            binding.btnUseEmergencyBrankas.visibility = View.GONE
            return
        }

        val status = viewModel.status.value ?: FinancialStatus.SULTAN
        val remainingToday = viewModel.remainingToday.value ?: 0.0
        val sisaUang = viewModel.sisaUang.value ?: 0.0
        val totalSpendable = sisaUang + remainingToday
        val brankasAvailable = budget.brankasAmount

        val canUseEmergencyBrankas = brankasAvailable > 0.0 &&
            (totalSpendable <= 0.0 || remainingToday <= 0.0 || status == FinancialStatus.DARURAT)

        binding.btnUseEmergencyBrankas.visibility =
            if (canUseEmergencyBrankas) View.VISIBLE else View.GONE

        when {
            totalSpendable <= 0.0 && brankasAvailable > 0.0 -> {
                binding.cardWarningBanner.visibility = View.VISIBLE
                binding.tvWarningText.text =
                    "Uang saku habis (Rp 0)! Kamu masih punya ${CurrencyFormatter.format(brankasAvailable)} di Brankas yang bisa dipakai."
            }
            remainingToday <= 0.0 && brankasAvailable > 0.0 -> {
                binding.cardWarningBanner.visibility = View.VISIBLE
                binding.tvWarningText.text =
                    "Jatah hari ini sudah habis. Cek Menu Hemat atau pakai dana Brankas (${CurrencyFormatter.format(brankasAvailable)}) jika mendesak."
            }
            status == FinancialStatus.DARURAT -> {
                binding.cardWarningBanner.visibility = View.VISIBLE
                binding.tvWarningText.text = if (brankasAvailable > 0.0) {
                    "Status darurat. Prioritaskan Menu Hemat atau cairkan sebagian dana Brankas."
                } else {
                    "Status darurat. Prioritaskan menu hemat dan tahan belanja tambahan."
                }
            }
            status == FinancialStatus.WASPADA -> {
                binding.cardWarningBanner.visibility = View.VISIBLE
                binding.tvWarningText.text = "Jatah harian mulai ketat. Cek rekomendasi menu hemat."
            }
            else -> {
                binding.cardWarningBanner.visibility = View.GONE
            }
        }
    }

    private fun showEmergencyBrankasDisburseDialog(suggestedAmount: Double? = null) {
        val budget = viewModel.latestBudget.value ?: return
        BrankasEmergencyDialog.showDisburseDialog(
            context = requireContext(),
            availableBrankas = budget.brankasAmount,
            isBrankasLocked = budget.isBrankasLocked,
            suggestedAmount = suggestedAmount
        ) { amount, mode ->
            viewModel.useBrankasForSpending(amount, mode) { actual ->
                if (!isAdded) return@useBrankasForSpending
                val modeMsg = if (mode == BudgetCalculator.BrankasDisbursementMode.FOR_TODAY) {
                    "ditambahkan ke jatah hari ini"
                } else {
                    "dibagi rata ke sisa hari siklus"
                }
                Toast.makeText(
                    requireContext(),
                    "${CurrencyFormatter.format(actual)} dari Brankas $modeMsg",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun setupClickListeners() {
        binding.btnQuickAddIncome.setOnClickListener {
            showAddTransactionDialog(editing = null, defaultIsExpense = false)
        }
        binding.btnQuickAddExpense.setOnClickListener {
            showAddTransactionDialog(editing = null, defaultIsExpense = true)
        }
        binding.pillHeroStatus.setOnClickListener {
            val status = viewModel.status.value
            if (viewModel.latestBudget.value != null &&
                (status == FinancialStatus.WASPADA || status == FinancialStatus.DARURAT)
            ) {
                navigateToTopLevelTab(R.id.nav_menu)
            } else {
                showSetupBudgetDialog()
            }
        }
        binding.cardStatusHero.setOnClickListener { showSetupBudgetDialog() }
        binding.btnHeroSetupCta.setOnClickListener { showSetupBudgetDialog() }
        binding.cardDashedCycleInfo.setOnClickListener { showSetupBudgetDialog() }
        binding.pillTopAllowance.setOnClickListener { showSetupBudgetDialog() }
        binding.pillHeroDailyAllowance.setOnClickListener { showSetupBudgetDialog() }
        binding.pillHeroAccount.setOnClickListener { openAuthScreen(AuthActivity.MODE_LOGIN) }
        binding.layoutProfileGreeting.setOnClickListener { showSettingsDialog() }
        binding.tvQuickEditBudget.setOnClickListener { showSetupBudgetDialog() }
        binding.btnToggleBalanceVisibility.setOnClickListener { toggleBalanceMasked() }

        // 3x2 Quick Action Grid
        binding.tileActionMenu.setOnClickListener {
            navigateToTopLevelTab(R.id.nav_menu)
        }
        binding.tileActionBrankas.setOnClickListener {
            navigateToTopLevelTab(R.id.nav_brankas)
        }
        binding.tileActionTarget.setOnClickListener {
            navigateToTopLevelTab(R.id.nav_target)
        }
        binding.tileActionBudget.setOnClickListener {
            showSetupBudgetDialog()
        }
        binding.tileActionReport.setOnClickListener {
            showExportReportDialog()
        }
        binding.tileActionMore.setOnClickListener {
            showSettingsDialog()
        }

        binding.rowOnboardStep1.setOnClickListener { showSetupBudgetDialog() }
        binding.rowOnboardStep2.setOnClickListener { showAddTransactionDialog(null) }
        binding.rowOnboardStep3.setOnClickListener {
            navigateToTopLevelTab(R.id.nav_menu)
        }
        binding.btnDismissOnboarding.setOnClickListener {
            AppPreferences.setOnboardingDismissed(requireContext(), true)
            renderOnboardingGuide()
        }

        binding.cardPortfolioBrankas.setOnClickListener {
            navigateToTopLevelTab(R.id.nav_brankas)
        }

        binding.btnGoMenuHemat.setOnClickListener {
            navigateToTopLevelTab(R.id.nav_menu)
        }
        binding.btnUseEmergencyBrankas.setOnClickListener {
            showEmergencyBrankasDisburseDialog()
        }
        binding.btnDailyReminder.setOnClickListener { showDailyReminderDialog() }
        binding.btnHeaderReminderGroup.setOnClickListener { showDailyReminderDialog() }
    }

    private fun navigateToTopLevelTab(@IdRes destinationId: Int) {
        PageTransitionNavigator.navigateToTab(findNavController(), destinationId)
    }

    private fun openAuthScreen(initialMode: Int = AuthActivity.MODE_LOGIN) {
        val intent = Intent(requireContext(), AuthActivity::class.java).apply {
            putExtra(AuthActivity.EXTRA_INITIAL_MODE, initialMode)
        }
        startActivity(intent)
    }

    private fun showDailyReminderDialog() {
        val ctx = requireContext()
        val enabled = ReminderScheduler.isEnabled(ctx)
        val hour = ReminderScheduler.getHour(ctx)
        val minute = ReminderScheduler.getMinute(ctx)
        val formatted = ReminderScheduler.formatTime(hour, minute)

        if (enabled) {
            KosSakuDialog.showConfirm(
                context = ctx,
                title = "Pengingat Harian Aktif",
                message = "Notifikasi akan muncul setiap hari agar kamu tidak lupa mencatat pengeluaran.",
                iconRes = R.drawable.ic_notification,
                tone = KosSakuDialog.Tone.PRIMARY,
                highlightLabel = "Jadwal Pengingat",
                highlightValue = "Setiap hari pukul $formatted",
                positiveText = "Ubah Jam",
                onPositive = { showReminderTimePicker(hour, minute) },
                neutralText = "Matikan Pengingat",
                onNeutral = {
                    ReminderScheduler.disableDailyReminder(ctx)
                    updateReminderIconState()
                    UiMotion.popIcon(binding.btnHeaderReminderGroup)
                    Toast.makeText(ctx, "Pengingat harian dimatikan", Toast.LENGTH_SHORT).show()
                },
                negativeText = getString(R.string.batal)
            )
        } else {
            KosSakuDialog.showConfirm(
                context = ctx,
                title = "Pengingat Harian",
                message = "Aktifkan pengingat agar kamu selalu ingat mencatat pengeluaran sebelum tidur.",
                iconRes = R.drawable.ic_notification,
                tone = KosSakuDialog.Tone.PRIMARY,
                highlightLabel = "Jadwal Default",
                highlightValue = "Setiap hari pukul $formatted",
                positiveText = "Aktifkan ($formatted)",
                onPositive = { enableReminderWithPermissionCheck(hour, minute) },
                neutralText = "Pilih Jam Lain",
                onNeutral = { showReminderTimePicker(hour, minute) },
                negativeText = getString(R.string.batal)
            )
        }
    }

    private fun showReminderTimePicker(initialHour: Int, initialMinute: Int) {
        val ctx = requireContext()
        TimePickerDialog(
            ctx,
            { _, pickedHour, pickedMinute ->
                enableReminderWithPermissionCheck(pickedHour, pickedMinute)
            },
            initialHour,
            initialMinute,
            true
        ).show()
    }

    private fun enableReminderWithPermissionCheck(hour: Int, minute: Int) {
        val ctx = requireContext()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingReminderSchedule = hour to minute
            requestReminderNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        applyDailyReminder(hour, minute)
    }

    private fun applyDailyReminder(hour: Int, minute: Int) {
        val ctx = requireContext()
        ReminderScheduler.enableDailyReminder(ctx, hour, minute)
        updateReminderIconState()
        UiMotion.popIcon(binding.btnHeaderReminderGroup)
        val label = ReminderScheduler.formatTime(hour, minute)
        Toast.makeText(ctx, "Pengingat harian disetel pukul $label", Toast.LENGTH_SHORT).show()
    }

    private fun showExportReportDialog() {
        val ctx = requireContext()
        KosSakuDialog.showPicker(
            context = ctx,
            title = "Bagikan Laporan Siklus",
            subtitle = "Pilih format laporan keuangan siklus berjalan",
            headerIconRes = R.drawable.ic_share,
            options = listOf(
                KosSakuDialog.PickerOption(
                    title = "Bagikan Ringkasan (Teks)",
                    subtitle = "Cocok dikirim langsung ke WhatsApp atau catatan",
                    iconRes = R.drawable.ic_share,
                    tone = KosSakuDialog.Tone.PRIMARY,
                    onClick = {
                        viewLifecycleOwner.lifecycleScope.launch {
                            val budget = viewModel.latestBudget.value
                            val cycleTx = withContext(Dispatchers.IO) {
                                viewModel.getCycleTransactionsSync(budget)
                            }
                            if (!isAdded) return@launch
                            val text = ReportExporter.buildTextSummary(
                                budget = budget,
                                sisaUang = viewModel.sisaUang.value ?: 0.0,
                                jatahHarian = viewModel.jatahHarian.value ?: 0.0,
                                spentCycle = viewModel.spentMonth.value ?: 0.0,
                                incomeCycle = viewModel.incomeCycle.value ?: 0.0,
                                breakdown = viewModel.categoryBreakdown.value.orEmpty(),
                                transactions = cycleTx
                            )
                            ReportExporter.shareTextReport(requireContext(), text)
                        }
                    }
                ),
                KosSakuDialog.PickerOption(
                    title = "Export File CSV",
                    subtitle = "Buka rapi di Microsoft Excel atau Google Sheets",
                    iconRes = R.drawable.ic_receipt,
                    tone = KosSakuDialog.Tone.INFO,
                    onClick = {
                        viewLifecycleOwner.lifecycleScope.launch {
                            val budget = viewModel.latestBudget.value
                            val cycleTx = withContext(Dispatchers.IO) {
                                viewModel.getCycleTransactionsSync(budget)
                            }
                            if (!isAdded) return@launch
                            if (cycleTx.isEmpty()) {
                                Toast.makeText(requireContext(), "Belum ada transaksi untuk diexport", Toast.LENGTH_SHORT).show()
                            } else {
                                val ok = ReportExporter.exportAndShareCsv(requireContext(), cycleTx)
                                if (!ok) {
                                    Toast.makeText(requireContext(), "Gagal membuat file CSV", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                )
            )
        )
    }

    private fun restorePendingDashboardDialog() {
        if (!isAdded || _binding == null || activeDialog?.isShowing == true) return
        if (uiDraftViewModel.pendingOpenSetupBudget) {
            uiDraftViewModel.pendingOpenSetupBudget = false
            showSetupBudgetDialog()
            return
        }
        when (val draft = uiDraftViewModel.activeDashboardDialog) {
            is UiDraftViewModel.DashboardDialogDraft.Settings -> showSettingsDialog(draft)
            is UiDraftViewModel.DashboardDialogDraft.SetupBudget -> showSetupBudgetDialog(draft)
            is UiDraftViewModel.DashboardDialogDraft.AddTransaction -> {
                val editingId = draft.editingTxId
                if (editingId != null) {
                    val tx = allTransactionsCache.firstOrNull { it.id == editingId }
                    if (tx != null) {
                        showAddTransactionDialog(editing = tx, restoringDraft = draft)
                    }
                } else {
                    showAddTransactionDialog(editing = null, restoringDraft = draft)
                }
            }
            is UiDraftViewModel.DashboardDialogDraft.TransactionDetail -> {
                val tx = allTransactionsCache.firstOrNull { it.id == draft.transactionId }
                if (tx != null) {
                    showTransactionDetailSheet(tx)
                }
            }
            null -> Unit
        }
    }

    private fun configureBottomSheet(sheet: BottomSheetDialog) {
        sheet.behavior.peekHeight = resources.displayMetrics.heightPixels
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
    }

    private fun showSettingsDialog(
        restoringDraft: UiDraftViewModel.DashboardDialogDraft.Settings? = null
    ) {
        val ctx = requireContext()
        val sheetBinding = DialogSettingsBinding.inflate(layoutInflater)
        val sheet = android.app.Dialog(ctx, R.style.ThemeOverlay_KosSaku_FullScreenDialog)
        sheet.setContentView(sheetBinding.root)
        sheet.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        val existingPhotoPath = AppPreferences.getProfilePhotoPath(ctx)
        val draft = restoringDraft ?: UiDraftViewModel.DashboardDialogDraft.Settings(
            profileNameText = AppPreferences.getProfileName(ctx),
            profileNoteText = AppPreferences.getProfileNote(ctx),
            profilePhotoPath = existingPhotoPath,
            originalProfilePhotoPath = existingPhotoPath
        )
        uiDraftViewModel.activeDashboardDialog = draft

        val colorOnSurface = ContextCompat.getColor(ctx, R.color.on_surface)
        val colorTertiary = ContextCompat.getColor(ctx, R.color.text_tertiary)
        val colorPrimary = ContextCompat.getColor(ctx, R.color.primary)

        fun maskPhone(phone: String): String {
            val cleaned = phone.trim()
            if (cleaned.length <= 4) return cleaned
            val visible = cleaned.takeLast(2)
            return "*".repeat((cleaned.length - 2).coerceAtLeast(4)) + visible
        }

        fun maskEmail(email: String): String {
            val atIndex = email.indexOf('@')
            if (atIndex <= 2) return email
            val local = email.substring(0, atIndex)
            val domain = email.substring(atIndex)
            return "${local.first()}${"*".repeat((local.length - 2).coerceAtLeast(3))}${local.last()}$domain"
        }

        fun renderSettingsAvatar(path: String?) {
            val isRemote = path?.startsWith("http", ignoreCase = true) == true
            val file = if (!isRemote) path?.let { File(it) }?.takeIf { it.exists() } else null
            if (isRemote || file != null) {
                sheetBinding.ivSettingsAvatarPlaceholder.visibility = View.GONE
                sheetBinding.ivSettingsAvatarPhoto.visibility = View.VISIBLE
                sheetBinding.ivSettingsAvatarPhoto.load(if (isRemote) path else file) {
                    crossfade(true)
                }
            } else {
                sheetBinding.ivSettingsAvatarPhoto.dispose()
                sheetBinding.ivSettingsAvatarPhoto.visibility = View.GONE
                sheetBinding.ivSettingsAvatarPlaceholder.visibility = View.VISIBLE
            }
        }

        fun refreshProfileRows() {
            val name = AppPreferences.getProfileName(ctx)
            val bio = AppPreferences.getProfileNote(ctx)
            val gender = AppPreferences.getProfileGender(ctx)
            val birthDate = AppPreferences.getProfileBirthDate(ctx)
            val phone = AppPreferences.getProfilePhone(ctx)
            val isLoggedIn = AppPreferences.isLoggedIn(ctx)

            sheetBinding.tvProfileNameValue.text = name
            sheetBinding.tvProfileNameValue.setTextColor(colorOnSurface)

            if (bio.isNotBlank()) {
                sheetBinding.tvProfileBioValue.text = bio
                sheetBinding.tvProfileBioValue.setTextColor(colorOnSurface)
            } else {
                sheetBinding.tvProfileBioValue.text = "Atur Sekarang"
                sheetBinding.tvProfileBioValue.setTextColor(colorTertiary)
            }

            if (gender.isNotBlank()) {
                sheetBinding.tvProfileGenderValue.text = gender
                sheetBinding.tvProfileGenderValue.setTextColor(colorOnSurface)
            } else {
                sheetBinding.tvProfileGenderValue.text = "Atur Sekarang"
                sheetBinding.tvProfileGenderValue.setTextColor(colorPrimary)
            }

            if (birthDate.isNotBlank()) {
                sheetBinding.tvProfileBirthDateValue.text = birthDate
                sheetBinding.tvProfileBirthDateValue.setTextColor(colorOnSurface)
            } else {
                sheetBinding.tvProfileBirthDateValue.text = "Atur Sekarang"
                sheetBinding.tvProfileBirthDateValue.setTextColor(colorTertiary)
            }

            if (phone.isNotBlank()) {
                sheetBinding.tvProfilePhoneValue.text = maskPhone(phone)
                sheetBinding.tvProfilePhoneValue.setTextColor(colorOnSurface)
            } else {
                sheetBinding.tvProfilePhoneValue.text = "Atur Sekarang"
                sheetBinding.tvProfilePhoneValue.setTextColor(colorTertiary)
            }

            sheetBinding.dividerSettingsLogout.visibility = if (isLoggedIn) View.VISIBLE else View.GONE
            sheetBinding.rowSettingsLogout.visibility = if (isLoggedIn) View.VISIBLE else View.GONE

            if (isLoggedIn) {
                val accountEmail = AppPreferences.getCurrentUserEmail(ctx)
                val accountProvider = AppPreferences.getCurrentUserProvider(ctx)
                val accountPersona = AppPreferences.getCurrentUserType(ctx)
                sheetBinding.tvProfileEmailValue.text = if (accountEmail.isNotBlank()) {
                    maskEmail(accountEmail)
                } else {
                    "Terhubung"
                }
                sheetBinding.tvProfileEmailValue.setTextColor(colorOnSurface)
                val providerLabel = if (accountProvider == "GOOGLE") "Akun Google" else "Akun Email"
                sheetBinding.tvSettingsAccountBadge.text =
                    "$providerLabel • ${UserPersonaType.label(accountPersona)}"
            } else {
                sheetBinding.tvProfileEmailValue.text = "Masuk / Buat Akun"
                sheetBinding.tvProfileEmailValue.setTextColor(colorPrimary)
                sheetBinding.tvSettingsAccountBadge.text = "Mode Tamu • Tersimpan Lokal"
            }

            val currentBudget = viewModel.latestBudget.value
            sheetBinding.tvSettingsBudgetStatus.text = when (currentBudget?.cycleType) {
                CycleType.BULANAN -> "Bulanan"
                CycleType.DUA_MINGGUAN -> "2 Mingguan"
                CycleType.MINGGUAN -> "Mingguan"
                CycleType.CUSTOM -> "Tiap ${currentBudget.cycleIntervalDays} Hari"
                else -> "Atur Sekarang"
            }
            sheetBinding.tvSettingsBudgetStatus.setTextColor(
                if (currentBudget != null) colorOnSurface else colorPrimary
            )
        }

        fun persistProfileUpdate(
            newName: String = AppPreferences.getProfileName(ctx),
            newNote: String = AppPreferences.getProfileNote(ctx),
            newPhoto: String? = AppPreferences.getProfilePhotoPath(ctx)
        ) {
            AppPreferences.setProfileName(ctx, newName)
            AppPreferences.setProfileNote(ctx, newNote)
            AppPreferences.setProfilePhotoPath(ctx, newPhoto)
            draft.profileNameText = newName
            draft.profileNoteText = newNote
            draft.profilePhotoPath = newPhoto
            draft.originalProfilePhotoPath = newPhoto
            viewModel.updateUserProfile(newName, newNote, newPhoto)
            renderProfileHeader()
            refreshProfileRows()
        }

        fun showTextInputDialog(
            title: String,
            hint: String,
            initialValue: String,
            inputType: Int,
            onSave: (String) -> Unit
        ) {
            KosSakuDialog.showTextInput(
                context = ctx,
                title = title,
                hint = hint,
                initialValue = initialValue,
                inputType = inputType,
                onSave = onSave
            )
        }

        fun openPhotoPickerOptions() {
            val hasPhoto = !AppPreferences.getProfilePhotoPath(ctx).isNullOrBlank()
            val options = mutableListOf(
                KosSakuDialog.PickerOption(
                    title = "Pilih dari Galeri",
                    subtitle = "Gunakan foto yang tersimpan di HP",
                    iconRes = R.drawable.ic_image,
                    tone = KosSakuDialog.Tone.PRIMARY,
                    onClick = { launchGalleryPicker() }
                ),
                KosSakuDialog.PickerOption(
                    title = "Ambil dari Kamera",
                    subtitle = "Ambil foto baru secara langsung",
                    iconRes = R.drawable.ic_camera,
                    tone = KosSakuDialog.Tone.INFO,
                    onClick = { launchCameraCapture() }
                )
            )
            if (hasPhoto) {
                options += KosSakuDialog.PickerOption(
                    title = "Hapus Foto Profil",
                    subtitle = "Kembali ke avatar bawaan KosSaku",
                    iconRes = R.drawable.ic_delete,
                    tone = KosSakuDialog.Tone.DANGER,
                    onClick = {
                        val oldPhoto = AppPreferences.getProfilePhotoPath(ctx)
                        persistProfileUpdate(newPhoto = null)
                        if (!oldPhoto.isNullOrBlank()) {
                            ImageStorageHelper.deleteImageIfExists(oldPhoto)
                        }
                        renderSettingsAvatar(null)
                        Toast.makeText(ctx, "Foto profil dihapus", Toast.LENGTH_SHORT).show()
                    }
                )
            }
            KosSakuDialog.showPicker(
                context = ctx,
                title = "Ubah Foto Profil",
                subtitle = "Pilih sumber foto profilmu",
                headerIconRes = R.drawable.ic_user_circle,
                options = options
            )
        }

        renderSettingsAvatar(draft.profilePhotoPath)
        refreshProfileRows()

        onPhotoSelectedCallback = { savedPath ->
            val oldPhoto = AppPreferences.getProfilePhotoPath(ctx)
            persistProfileUpdate(newPhoto = savedPath)
            if (!oldPhoto.isNullOrBlank() && oldPhoto != savedPath) {
                ImageStorageHelper.deleteImageIfExists(oldPhoto)
            }
            renderSettingsAvatar(savedPath)
            Toast.makeText(ctx, "Foto profil diperbarui", Toast.LENGTH_SHORT).show()
        }

        sheetBinding.cardSettingsAvatar.setOnClickListener { openPhotoPickerOptions() }
        sheetBinding.btnChangeProfilePhoto.setOnClickListener { openPhotoPickerOptions() }

        sheetBinding.rowProfileName.setOnClickListener {
            showTextInputDialog(
                title = "Ubah Nama",
                hint = "Nama tampilan (cth: Anak Kos)",
                initialValue = AppPreferences.getProfileName(ctx),
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
            ) { value ->
                persistProfileUpdate(newName = value)
                Toast.makeText(ctx, "Nama diperbarui", Toast.LENGTH_SHORT).show()
            }
        }

        sheetBinding.rowProfileBio.setOnClickListener {
            showTextInputDialog(
                title = "Ubah Bio / Info Kos",
                hint = "Info kos / kampus (opsional)",
                initialValue = AppPreferences.getProfileNote(ctx),
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            ) { value ->
                persistProfileUpdate(newNote = value)
                Toast.makeText(ctx, "Bio diperbarui", Toast.LENGTH_SHORT).show()
            }
        }

        sheetBinding.rowProfileGender.setOnClickListener {
            val genders = listOf("Laki-laki", "Perempuan", "Lainnya")
            val currentGender = AppPreferences.getProfileGender(ctx)
            KosSakuDialog.showPicker(
                context = ctx,
                title = "Pilih Jenis Kelamin",
                headerIconRes = R.drawable.ic_user_circle,
                options = genders.map { gender ->
                    KosSakuDialog.PickerOption(
                        title = gender,
                        iconRes = R.drawable.ic_user_circle,
                        isSelected = gender == currentGender,
                        onClick = {
                            AppPreferences.setProfileGender(ctx, gender)
                            refreshProfileRows()
                            Toast.makeText(ctx, "Jenis kelamin diperbarui", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            )
        }

        sheetBinding.rowProfileBirthDate.setOnClickListener {
            val utcZone = TimeZone.getTimeZone("UTC")
            val todayUtc = MaterialDatePicker.todayInUtcMilliseconds()
            val constraints = CalendarConstraints.Builder()
                .setEnd(todayUtc)
                .setValidator(DateValidatorPointBackward.now())
                .build()
            val picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Pilih Tanggal Lahir")
                .setCalendarConstraints(constraints)
                .build()
            picker.addOnPositiveButtonClickListener { utcSelection ->
                val cal = Calendar.getInstance(utcZone).apply { timeInMillis = utcSelection }
                val formatted = String.format(
                    java.util.Locale.getDefault(),
                    "%02d/%02d/%04d",
                    cal.get(Calendar.DAY_OF_MONTH),
                    cal.get(Calendar.MONTH) + 1,
                    cal.get(Calendar.YEAR)
                )
                AppPreferences.setProfileBirthDate(ctx, formatted)
                refreshProfileRows()
                Toast.makeText(ctx, "Tanggal lahir diperbarui", Toast.LENGTH_SHORT).show()
            }
            picker.show(parentFragmentManager, "profile_birth_date_picker")
        }

        sheetBinding.rowProfilePhone.setOnClickListener {
            showTextInputDialog(
                title = "Ubah No. Handphone",
                hint = "Contoh: 081234567890",
                initialValue = AppPreferences.getProfilePhone(ctx),
                inputType = android.text.InputType.TYPE_CLASS_PHONE
            ) { value ->
                AppPreferences.setProfilePhone(ctx, value)
                refreshProfileRows()
                Toast.makeText(ctx, "No. Handphone diperbarui", Toast.LENGTH_SHORT).show()
            }
        }

        sheetBinding.rowProfileEmail.setOnClickListener {
            if (AppPreferences.isLoggedIn(ctx)) {
                val email = AppPreferences.getCurrentUserEmail(ctx).ifBlank { "-" }
                val provider = if (AppPreferences.getCurrentUserProvider(ctx) == "GOOGLE") "Google" else "Email"
                KosSakuDialog.showConfirm(
                    context = ctx,
                    title = "Informasi Akun",
                    message = "Akunmu terhubung dan otomatis sinkron dengan data KosSaku.",
                    iconRes = R.drawable.ic_user_circle,
                    tone = KosSakuDialog.Tone.PRIMARY,
                    highlightLabel = "Metode: $provider",
                    highlightValue = email,
                    positiveText = "Tutup",
                    negativeText = null
                )
            } else {
                KosSakuDialog.showPicker(
                    context = ctx,
                    title = "Akun KosSaku (Opsional)",
                    subtitle = "Masuk atau daftar agar datamu tersimpan aman di akun",
                    headerIconRes = R.drawable.ic_user_circle,
                    options = listOf(
                        KosSakuDialog.PickerOption(
                            title = "Masuk ke Akun",
                            subtitle = "Lanjutkan dengan akun KosSaku atau Google",
                            iconRes = R.drawable.ic_user_circle,
                            onClick = {
                                sheet.dismiss()
                                openAuthScreen(AuthActivity.MODE_LOGIN)
                            }
                        ),
                        KosSakuDialog.PickerOption(
                            title = "Buat Akun Baru",
                            subtitle = "Daftar gratis untuk sinkronisasi perangkat",
                            iconRes = R.drawable.ic_add_circle_outline,
                            onClick = {
                                sheet.dismiss()
                                openAuthScreen(AuthActivity.MODE_REGISTER)
                            }
                        )
                    )
                )
            }
        }

        val reminderEnabled = ReminderScheduler.isEnabled(ctx)
        sheetBinding.tvSettingsReminderStatus.text = if (reminderEnabled) {
            ReminderScheduler.formatTime(ReminderScheduler.getHour(ctx), ReminderScheduler.getMinute(ctx))
        } else {
            "Belum aktif"
        }

        val currentDark = AppPreferences.isDarkMode(ctx)
        sheetBinding.switchDarkMode.isChecked = currentDark
        sheetBinding.switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked != AppPreferences.isDarkMode(ctx)) {
                captureActiveDialogDraft?.invoke()
                AppPreferences.setDarkMode(ctx, isChecked)
            }
        }

        sheetBinding.switchReducedMotion.isChecked = AppPreferences.isReducedMotion(ctx)
        sheetBinding.switchReducedMotion.setOnCheckedChangeListener { _, isChecked ->
            AppPreferences.setReducedMotion(ctx, isChecked)
            val msg = if (isChecked) {
                "Mode Kurangi Gerakan aktif"
            } else {
                "Animasi gerakan diaktifkan kembali"
            }
            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        }

        sheetBinding.rowSettingsBudget.setOnClickListener {
            sheet.dismiss()
            showSetupBudgetDialog()
        }

        sheetBinding.rowSettingsReminder.setOnClickListener {
            sheet.dismiss()
            showDailyReminderDialog()
        }

        sheetBinding.rowSettingsReport.setOnClickListener {
            sheet.dismiss()
            showExportReportDialog()
        }

        sheetBinding.rowSettingsDemoData.setOnClickListener {
            KosSakuDialog.showConfirm(
                context = ctx,
                title = "Muat Data Simulasi?",
                message = "Aplikasi akan diisi contoh data anak kos 7 hari terakhir (uang saku Rp 1,5 jt, brankas terkunci, grafik tren, dan kantong saku).\n\nBisa direset kapan saja lewat Reset Data Saku.",
                iconRes = R.drawable.ic_pie_chart,
                tone = KosSakuDialog.Tone.PRIMARY,
                positiveText = "Muat Data Demo",
                onPositive = {
                    AppPreferences.setOnboardingDismissed(ctx, true)
                    viewModel.seedExpoDemoData {
                        if (isAdded && _binding != null) {
                            renderOnboardingGuide()
                            Toast.makeText(
                                requireContext(),
                                "Data simulasi 7 hari berhasil dimuat!",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    sheet.dismiss()
                },
                negativeText = getString(R.string.batal)
            )
        }

        sheetBinding.rowSettingsResetData.setOnClickListener {
            KosSakuDialog.showConfirm(
                context = ctx,
                title = "Reset Data Saku?",
                message = "Semua pengaturan uang saku, riwayat transaksi, brankas, kantong saku, dan menu custom akan dikosongkan ke Rp 0.\n\nNama profil dan pilihan tema tetap tersimpan.",
                iconRes = R.drawable.ic_warning_triangle,
                tone = KosSakuDialog.Tone.DANGER,
                positiveText = "Ya, Reset",
                onPositive = {
                    AppPreferences.setOnboardingDismissed(ctx, false)
                    uiDraftViewModel.txFilter = "all"
                    uiDraftViewModel.txPeriodFilter = "all"
                    uiDraftViewModel.txSearchQuery = ""
                    uiDraftViewModel.isTxSearchVisible = false

                    viewModel.resetAllFinancialData {
                        if (isAdded && _binding != null) {
                            renderOnboardingGuide()
                            Toast.makeText(
                                requireContext(),
                                "Data berhasil direset ke awal (Rp 0)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    sheet.dismiss()
                },
                negativeText = getString(R.string.batal)
            )
        }

        sheetBinding.rowSettingsLogout.setOnClickListener {
            val emailInfo = AppPreferences.getCurrentUserEmail(ctx)
                .takeIf { it.isNotBlank() }
            KosSakuDialog.showConfirm(
                context = ctx,
                title = "Keluar dari Akun?",
                message = "Kamu akan kembali ke Mode Tamu. Data uang saku, transaksi, brankas, dan kantong akun ini tetap tersimpan aman saat kamu masuk lagi.",
                iconRes = R.drawable.ic_logout,
                tone = KosSakuDialog.Tone.WARNING,
                highlightLabel = if (emailInfo != null) "Akun Aktif" else null,
                highlightValue = emailInfo,
                positiveText = "Keluar Akun",
                onPositive = {
                    sheet.dismiss()
                    val appCtx = requireContext().applicationContext
                    viewLifecycleOwner.lifecycleScope.launch {
                        runCatching {
                            CredentialManager.create(appCtx)
                                .clearCredentialState(ClearCredentialStateRequest())
                        }
                        AppPreferences.clearCurrentUserSession(appCtx)
                        (appCtx as KosSakuApp).repository.signOut()
                        if (!isAdded || _binding == null) return@launch
                        renderProfileHeader()
                        renderOnboardingGuide()
                        Toast.makeText(
                            requireContext(),
                            "Berhasil keluar ke Mode Tamu",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                negativeText = getString(R.string.batal)
            )
        }

        sheetBinding.btnCloseSettings.setOnClickListener { sheet.dismiss() }

        captureActiveDialogDraft = {
            draft.profileNameText = AppPreferences.getProfileName(ctx)
            draft.profileNoteText = AppPreferences.getProfileNote(ctx)
            draft.profilePhotoPath = AppPreferences.getProfilePhotoPath(ctx)
        }
        activeDialog = sheet

        sheet.setOnDismissListener {
            onPhotoSelectedCallback = null
            if (activeDialog === sheet) {
                activeDialog = null
                captureActiveDialogDraft = null
            }
            if (!isDismissingForConfigChange &&
                uiDraftViewModel.activeDashboardDialog is UiDraftViewModel.DashboardDialogDraft.Settings
            ) {
                uiDraftViewModel.activeDashboardDialog = null
            }
        }

        sheet.show()
    }

    private fun showAddTransactionDialog(
        editing: Transaction? = null,
        initialImagePath: String? = null,
        defaultIsExpense: Boolean = true,
        restoringDraft: UiDraftViewModel.DashboardDialogDraft.AddTransaction? = null
    ) {
        val sheetBinding = DialogAddTransactionBinding.inflate(layoutInflater)
        val sheet = android.app.Dialog(requireContext(), R.style.ThemeOverlay_KosSaku_FullScreenDialog)
        sheet.setContentView(sheetBinding.root)
        sheet.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        val remainingTodayNow = viewModel.remainingToday.value ?: 0.0
        sheetBinding.tvTxBalanceSubtitle.text = if (viewModel.latestBudget.value != null) {
            "Sisa jatah hari ini: ${CurrencyFormatter.format(remainingTodayNow)}"
        } else {
            "Saku harian belum diatur"
        }

        val todayStart = DateUtils.getStartOfDay()
        val yesterdayStart = DateUtils.getStartOfPreviousDay(todayStart)

        val draft = restoringDraft ?: UiDraftViewModel.DashboardDialogDraft.AddTransaction(
            editingTxId = editing?.id,
            isExpense = editing?.isExpense ?: defaultIsExpense,
            amountText = editing?.let { CurrencyFormatter.formatPlainNumber(it.amount) }.orEmpty(),
            descriptionText = editing?.description.orEmpty(),
            expenseCategory = if (editing != null && editing.isExpense) editing.category else "makan",
            incomeCategory = if (editing != null && !editing.isExpense) editing.category else "kiriman",
            selectedDateMillis = editing?.let { DateUtils.getStartOfDayFor(it.date) } ?: todayStart,
            imagePath = initialImagePath ?: editing?.imagePath,
            originalImagePath = editing?.imagePath
        )
        uiDraftViewModel.activeDashboardDialog = draft

        var isExpense = draft.isExpense
        var selectedExpenseCategory = draft.expenseCategory
        var selectedIncomeCategory = draft.incomeCategory
        var selectedDateStart: Long = draft.selectedDateMillis?.let { DateUtils.getStartOfDayFor(it) } ?: todayStart
        val originalImagePath = draft.originalImagePath
        var attachedImagePath: String? = draft.imagePath
        var isSaved = false

        fun syncDateChipsUI() {
            when (selectedDateStart) {
                todayStart -> {
                    sheetBinding.chipDateCustom.text = "Pilih tanggal"
                    if (!sheetBinding.chipDateToday.isChecked) {
                        sheetBinding.chipDateToday.isChecked = true
                    }
                }
                yesterdayStart -> {
                    sheetBinding.chipDateCustom.text = "Pilih tanggal"
                    if (!sheetBinding.chipDateYesterday.isChecked) {
                        sheetBinding.chipDateYesterday.isChecked = true
                    }
                }
                else -> {
                    sheetBinding.chipDateCustom.text = DateUtils.formatDate(selectedDateStart)
                    if (!sheetBinding.chipDateCustom.isChecked) {
                        sheetBinding.chipDateCustom.isChecked = true
                    }
                }
            }
        }
        syncDateChipsUI()

        sheetBinding.chipDateToday.setOnClickListener {
            selectedDateStart = todayStart
            draft.selectedDateMillis = selectedDateStart
            syncDateChipsUI()
        }
        sheetBinding.chipDateYesterday.setOnClickListener {
            selectedDateStart = yesterdayStart
            draft.selectedDateMillis = selectedDateStart
            syncDateChipsUI()
        }
        sheetBinding.chipDateCustom.setOnClickListener {
            val utcZone = TimeZone.getTimeZone("UTC")
            val localToday = Calendar.getInstance().apply { timeInMillis = todayStart }
            val todayUtcMillis = Calendar.getInstance(utcZone).apply {
                clear()
                set(
                    localToday.get(Calendar.YEAR),
                    localToday.get(Calendar.MONTH),
                    localToday.get(Calendar.DAY_OF_MONTH)
                )
            }.timeInMillis

            val localSelected = Calendar.getInstance().apply { timeInMillis = selectedDateStart }
            val selectedUtcMillis = Calendar.getInstance(utcZone).apply {
                clear()
                set(
                    localSelected.get(Calendar.YEAR),
                    localSelected.get(Calendar.MONTH),
                    localSelected.get(Calendar.DAY_OF_MONTH)
                )
            }.timeInMillis

            val constraints = CalendarConstraints.Builder()
                .setEnd(todayUtcMillis)
                .setValidator(DateValidatorPointBackward.before(todayUtcMillis + 12L * 60L * 60L * 1000L))
                .build()

            val picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Pilih Tanggal Transaksi")
                .setSelection(minOf(selectedUtcMillis, todayUtcMillis))
                .setCalendarConstraints(constraints)
                .build()

            var picked = false
            picker.addOnPositiveButtonClickListener { utcSelection ->
                picked = true
                val utcCal = Calendar.getInstance(utcZone).apply { timeInMillis = utcSelection }
                val chosenLocal = Calendar.getInstance().apply {
                    set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                    set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                    set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                selectedDateStart = chosenLocal.timeInMillis
                draft.selectedDateMillis = selectedDateStart
                syncDateChipsUI()
            }
            picker.addOnDismissListener {
                if (!picked) {
                    syncDateChipsUI()
                }
            }
            picker.show(parentFragmentManager, "tx_date_picker")
        }

        fun updateIncomeImpactPreview() {
            if (isExpense || editing != null) {
                sheetBinding.layoutIncomePreview.visibility = View.GONE
                return
            }
            sheetBinding.layoutIncomePreview.visibility = View.VISIBLE
            val amount = CurrencyFormatter.parsePlainNumber(sheetBinding.etAmount.text?.toString()) ?: 0.0
            val preview = if (amount > 0.0) viewModel.previewWithAdditionalIncome(amount) else null
            if (preview != null) {
                val oldDaily = viewModel.jatahHarian.value ?: 0.0
                val deltaDaily = (preview.jatahHarian - oldDaily).coerceAtLeast(0.0)
                val deltaSuffix = if (deltaDaily >= 1.0) {
                    " (+${CurrencyFormatter.format(deltaDaily)}/hr)"
                } else {
                    ""
                }
                sheetBinding.tvIncomePreviewTitle.text =
                    "Langsung menambah saldo +${CurrencyFormatter.format(amount)}"
                sheetBinding.tvIncomePreviewDetail.text =
                    "Sisa jatah hari ini: ${CurrencyFormatter.format(preview.remainingToday)} • " +
                        "Jatah harian: ${CurrencyFormatter.format(preview.jatahHarian)}$deltaSuffix • " +
                        "Sisa uang saku: ${CurrencyFormatter.format(preview.sisaUang)}"
            } else if (viewModel.latestBudget.value == null) {
                sheetBinding.tvIncomePreviewTitle.text = "Pemasukan tambahan"
                sheetBinding.tvIncomePreviewDetail.text =
                    "Atur uang & siklus di 'Atur Saku' agar pemasukan otomatis menghitung jatah harianmu."
            } else {
                sheetBinding.tvIncomePreviewTitle.text = "Tanpa ubah total uang awal"
                sheetBinding.tvIncomePreviewDetail.text =
                    "Pemasukan otomatis menambah sisa uang & jatah harian siklus ini."
            }
        }

        fun updateSummaryBar() {
            val amount = CurrencyFormatter.parsePlainNumber(sheetBinding.etAmount.text?.toString()) ?: 0.0
            sheetBinding.tvSummaryBarLabel.text =
                if (isExpense) "Total Pengeluaran" else "Total Pemasukan"
            sheetBinding.tvSummaryBarAmount.text = CurrencyFormatter.format(amount)
            val amountColor = ContextCompat.getColor(
                requireContext(),
                if (isExpense) R.color.on_surface else R.color.income_green
            )
            sheetBinding.tvSummaryBarAmount.setTextColor(amountColor)
        }

        fun updateTypeUI() {
            sheetBinding.chipGroupCategory.visibility = if (isExpense) View.VISIBLE else View.GONE
            sheetBinding.chipGroupIncomeCategory.visibility = if (isExpense) View.GONE else View.VISIBLE
            if (editing == null) {
                sheetBinding.tvExpenseSheetTitle.text =
                    if (isExpense) "Catat Pengeluaran" else "Tambah Pemasukan"
                sheetBinding.tvExpenseSheetSub.text = if (isExpense) {
                    "Memotong jatah hari ini — sisa uang tetap aman"
                } else {
                    "Menambah sisa uang & jatah harian tanpa ubah total awal"
                }
                sheetBinding.btnSaveExpense.text =
                    if (isExpense) getString(R.string.simpan) else "Tambah"
            }
            sheetBinding.etDescription.hint = if (isExpense) {
                "Masukkan deskripsi (cth: Makan siang)"
            } else {
                "Sumber pemasukan (cth: Freelance, Kiriman)"
            }
            updateIncomeImpactPreview()
            updateSummaryBar()
        }

        if (editing != null) {
            sheetBinding.tvExpenseSheetTitle.text = "Edit transaksi"
            sheetBinding.tvExpenseSheetSub.text = "Perbarui nominal, kategori, atau foto bukti"
            sheetBinding.btnSaveExpense.text = "Simpan Perubahan"
        }

        if (isExpense) {
            sheetBinding.chipTypeExpense.isChecked = true
        } else {
            sheetBinding.chipTypeIncome.isChecked = true
        }
        when (selectedExpenseCategory) {
            "makan" -> sheetBinding.chipMakan.isChecked = true
            "transport" -> sheetBinding.chipTransport.isChecked = true
            "jajan" -> sheetBinding.chipJajan.isChecked = true
            "laundry" -> sheetBinding.chipLaundry.isChecked = true
            "pulsa" -> sheetBinding.chipPulsa.isChecked = true
            "tabungan" -> sheetBinding.chipTabungan.isChecked = true
            else -> sheetBinding.chipLainnya.isChecked = true
        }
        when (selectedIncomeCategory) {
            "kiriman" -> sheetBinding.chipIncomeKiriman.isChecked = true
            "freelance" -> sheetBinding.chipIncomeFreelance.isChecked = true
            "bonus" -> sheetBinding.chipIncomeBonus.isChecked = true
            "beasiswa" -> sheetBinding.chipIncomeBeasiswa.isChecked = true
            else -> sheetBinding.chipIncomeLainnya.isChecked = true
        }
        if (draft.amountText.isNotEmpty()) {
            sheetBinding.etAmount.setText(draft.amountText)
            sheetBinding.etAmount.setSelection(draft.amountText.length)
        }
        if (draft.descriptionText.isNotEmpty()) {
            sheetBinding.etDescription.setText(draft.descriptionText)
            sheetBinding.etDescription.setSelection(draft.descriptionText.length)
        }
        sheetBinding.tvDescCharCount.text = "${draft.descriptionText.length}/140"
        updateTypeUI()

        CurrencyFormatter.attachThousandSeparator(sheetBinding.etAmount) {
            sheetBinding.tilExpenseAmount.error = null
            draft.amountText = sheetBinding.etAmount.text?.toString().orEmpty()
            updateIncomeImpactPreview()
            updateSummaryBar()
        }
        sheetBinding.etDescription.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val value = s?.toString().orEmpty()
                draft.descriptionText = value
                sheetBinding.tvDescCharCount.text = "${value.length}/140"
            }
        })

        fun updatePhotoPreviewUI() {
            val file = attachedImagePath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
            if (file != null) {
                sheetBinding.layoutPhotoButtons.visibility = View.GONE
                sheetBinding.cardPhotoPreview.visibility = View.VISIBLE
                sheetBinding.ivExpensePreview.load(file) {
                    size(800, 800)
                    crossfade(150)
                }
            } else {
                sheetBinding.ivExpensePreview.dispose()
                sheetBinding.layoutPhotoButtons.visibility = View.VISIBLE
                sheetBinding.cardPhotoPreview.visibility = View.GONE
                sheetBinding.ivExpensePreview.setImageDrawable(null)
            }
        }
        updatePhotoPreviewUI()

        onPhotoSelectedCallback = { newPath ->
            if (attachedImagePath != null && attachedImagePath != newPath && attachedImagePath != originalImagePath) {
                ImageStorageHelper.deleteImageIfExists(attachedImagePath)
            }
            attachedImagePath = newPath
            draft.imagePath = newPath
            updatePhotoPreviewUI()
        }

        sheetBinding.chipGroupTxType.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                isExpense = checkedIds[0] == R.id.chipTypeExpense
                draft.isExpense = isExpense
                updateTypeUI()
            }
        }

        sheetBinding.chipGroupCategory.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                selectedExpenseCategory = when (checkedIds[0]) {
                    R.id.chipMakan -> "makan"
                    R.id.chipTransport -> "transport"
                    R.id.chipJajan -> "jajan"
                    R.id.chipLaundry -> "laundry"
                    R.id.chipPulsa -> "pulsa"
                    R.id.chipTabungan -> "tabungan"
                    else -> "lainnya"
                }
                draft.expenseCategory = selectedExpenseCategory
            }
        }

        sheetBinding.chipGroupIncomeCategory.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                selectedIncomeCategory = when (checkedIds[0]) {
                    R.id.chipIncomeKiriman -> "kiriman"
                    R.id.chipIncomeFreelance -> "freelance"
                    R.id.chipIncomeBonus -> "bonus"
                    R.id.chipIncomeBeasiswa -> "beasiswa"
                    else -> "pemasukan"
                }
                draft.incomeCategory = selectedIncomeCategory
            }
        }

        sheetBinding.btnTakePhoto.setOnClickListener { launchCameraCapture() }
        sheetBinding.btnPickGallery.setOnClickListener { launchGalleryPicker() }

        sheetBinding.btnChangePhoto.setOnClickListener {
            KosSakuDialog.showPicker(
                context = requireContext(),
                title = "Ganti Foto Bukti",
                subtitle = "Pilih sumber foto transaksi",
                headerIconRes = R.drawable.ic_camera,
                options = listOf(
                    KosSakuDialog.PickerOption(
                        title = "Ambil dari Kamera",
                        subtitle = "Foto struk atau barang langsung",
                        iconRes = R.drawable.ic_camera,
                        onClick = { launchCameraCapture() }
                    ),
                    KosSakuDialog.PickerOption(
                        title = "Pilih dari Galeri",
                        subtitle = "Ambil foto yang sudah tersimpan",
                        iconRes = R.drawable.ic_image,
                        onClick = { launchGalleryPicker() }
                    )
                )
            )
        }

        sheetBinding.btnRemovePhoto.setOnClickListener {
            if (attachedImagePath != originalImagePath) {
                ImageStorageHelper.deleteImageIfExists(attachedImagePath)
            }
            attachedImagePath = null
            draft.imagePath = null
            updatePhotoPreviewUI()
        }

        sheetBinding.btnCloseExpenseSheet.setOnClickListener { sheet.dismiss() }
        sheetBinding.btnCancelExpense.setOnClickListener { sheet.dismiss() }
        UiMotion.attachPressBounce(sheetBinding.btnSaveExpense, sheetBinding.btnCancelExpense)

        sheetBinding.btnSaveExpense.setOnClickListener {
            val amount = CurrencyFormatter.parsePlainNumber(sheetBinding.etAmount.text?.toString()) ?: 0.0
            val description = sheetBinding.etDescription.text?.toString()?.trim().orEmpty()

            if (amount <= 0.0) {
                val msg = if (isExpense) {
                    "Masukkan nominal pengeluaran"
                } else {
                    "Masukkan nominal pemasukan"
                }
                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                sheetBinding.etAmount.requestFocus()
                return@setOnClickListener
            }

            val finalCategory = if (isExpense) selectedExpenseCategory else selectedIncomeCategory
            val finalDesc = description.ifBlank { TransactionAdapter.getCategoryLabel(finalCategory) }
            val refTimeCal = Calendar.getInstance().apply {
                timeInMillis = editing?.date ?: System.currentTimeMillis()
            }
            val finalTimestamp = if (selectedDateStart == todayStart && editing == null) {
                System.currentTimeMillis()
            } else if (editing != null && DateUtils.getStartOfDayFor(editing.date) == selectedDateStart) {
                editing.date
            } else {
                Calendar.getInstance().apply {
                    timeInMillis = selectedDateStart
                    set(Calendar.HOUR_OF_DAY, refTimeCal.get(Calendar.HOUR_OF_DAY))
                    set(Calendar.MINUTE, refTimeCal.get(Calendar.MINUTE))
                    set(Calendar.SECOND, refTimeCal.get(Calendar.SECOND))
                }.timeInMillis
            }

            if (editing != null) {
                isSaved = true
                if (originalImagePath != null && originalImagePath != attachedImagePath) {
                    ImageStorageHelper.deleteImageIfExists(originalImagePath)
                }
                viewModel.updateTransaction(
                    editing.copy(
                        amount = amount,
                        category = finalCategory,
                        description = finalDesc,
                        date = finalTimestamp,
                        imagePath = attachedImagePath,
                        isExpense = isExpense
                    )
                )
                Toast.makeText(requireContext(), "Transaksi berhasil diperbarui", Toast.LENGTH_SHORT).show()
                sheet.dismiss()
            } else {
                val newTx = Transaction(
                    amount = amount,
                    category = finalCategory,
                    description = finalDesc,
                    date = finalTimestamp,
                    imagePath = attachedImagePath,
                    isExpense = isExpense
                )
                val budget = viewModel.latestBudget.value
                val totalSpendable = (viewModel.sisaUang.value ?: 0.0) + (viewModel.remainingToday.value ?: 0.0)
                val brankasAvailable = budget?.brankasAmount ?: 0.0

                if (isExpense &&
                    budget != null &&
                    selectedDateStart == todayStart &&
                    amount > totalSpendable &&
                    brankasAvailable > 0.0
                ) {
                    BrankasEmergencyDialog.showShortfallPrompt(
                        context = requireContext(),
                        expenseDesc = finalDesc,
                        expenseAmount = amount,
                        totalSpendable = totalSpendable,
                        availableBrankas = brankasAvailable,
                        onCoverFromBrankas = { coverAmount ->
                            isSaved = true
                            viewModel.addTransactionWithBrankasCover(newTx, coverAmount)
                            Toast.makeText(
                                requireContext(),
                                "Pengeluaran dicatat memakai ${CurrencyFormatter.format(coverAmount)} dari Brankas",
                                Toast.LENGTH_LONG
                            ).show()
                            sheet.dismiss()
                        },
                        onOpenCustomDisburse = { suggested ->
                            showEmergencyBrankasDisburseDialog(suggestedAmount = maxOf(suggested, amount))
                        },
                        onRecordAnyway = {
                            isSaved = true
                            viewModel.addTransaction(newTx)
                            Toast.makeText(requireContext(), "Pengeluaran berhasil dicatat", Toast.LENGTH_SHORT).show()
                            sheet.dismiss()
                        }
                    )
                    return@setOnClickListener
                }

                isSaved = true
                viewModel.addTransaction(newTx)
                val msg = if (isExpense) "Pengeluaran berhasil dicatat" else "Pemasukan berhasil dicatat"
                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                sheet.dismiss()
            }
        }

        captureActiveDialogDraft = {
            draft.isExpense = isExpense
            draft.amountText = sheetBinding.etAmount.text?.toString().orEmpty()
            draft.descriptionText = sheetBinding.etDescription.text?.toString().orEmpty()
            draft.expenseCategory = selectedExpenseCategory
            draft.incomeCategory = selectedIncomeCategory
            draft.selectedDateMillis = selectedDateStart
            draft.imagePath = attachedImagePath
        }
        activeDialog = sheet

        sheet.setOnDismissListener {
            onPhotoSelectedCallback = null
            if (activeDialog === sheet) {
                activeDialog = null
                captureActiveDialogDraft = null
            }
            if (!isDismissingForConfigChange) {
                if (uiDraftViewModel.activeDashboardDialog is UiDraftViewModel.DashboardDialogDraft.AddTransaction) {
                    uiDraftViewModel.activeDashboardDialog = null
                }
                if (!isSaved && attachedImagePath != null && attachedImagePath != originalImagePath) {
                    ImageStorageHelper.deleteImageIfExists(attachedImagePath)
                }
            }
        }

        sheet.show()
    }

    private fun showTransactionDetailSheet(transaction: Transaction) {
        val detailBinding = DialogTransactionDetailBinding.inflate(layoutInflater)
        val sheet = BottomSheetDialog(requireContext(), R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        sheet.setContentView(detailBinding.root)
        configureBottomSheet(sheet)

        uiDraftViewModel.activeDashboardDialog =
            UiDraftViewModel.DashboardDialogDraft.TransactionDetail(transaction.id)

        var currentTx = transaction

        detailBinding.tvDetailHeaderTitle.text =
            if (currentTx.isExpense) "Detail pengeluaran" else "Detail pemasukan"
        detailBinding.tvDetailCategory.text =
            TransactionAdapter.getCategoryLabel(currentTx.category).uppercase()
        detailBinding.tvDetailDate.text = DateUtils.formatDateTime(currentTx.date)
        detailBinding.tvDetailDescription.text = currentTx.description
        if (currentTx.isExpense) {
            detailBinding.tvDetailAmount.text = "-${CurrencyFormatter.format(currentTx.amount)}"
            detailBinding.tvDetailAmount.setTextColor(ContextCompat.getColor(requireContext(), R.color.on_surface))
        } else {
            detailBinding.tvDetailAmount.text = "+${CurrencyFormatter.format(currentTx.amount)}"
            detailBinding.tvDetailAmount.setTextColor(ContextCompat.getColor(requireContext(), R.color.income_green))
        }

        fun renderDetailPhoto() {
            val file = currentTx.imagePath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
            if (file != null) {
                detailBinding.cardDetailPhoto.visibility = View.VISIBLE
                detailBinding.layoutDetailNoPhoto.visibility = View.GONE
                detailBinding.ivDetailPhoto.load(file) {
                    size(1080, 1080)
                    crossfade(150)
                }
            } else {
                detailBinding.ivDetailPhoto.dispose()
                detailBinding.cardDetailPhoto.visibility = View.GONE
                detailBinding.layoutDetailNoPhoto.visibility = View.VISIBLE
                detailBinding.ivDetailPhoto.setImageDrawable(null)
            }
        }

        renderDetailPhoto()

        pendingDetailTxId = currentTx.id
        onPhotoSelectedCallback = { savedPath ->
            val oldPath = currentTx.imagePath
            if (oldPath != null && oldPath != savedPath) {
                ImageStorageHelper.deleteImageIfExists(oldPath)
            }
            val updated = currentTx.copy(imagePath = savedPath)
            currentTx = updated
            viewModel.updateTransaction(updated)
            renderDetailPhoto()
            Toast.makeText(requireContext(), "Foto detail ditambahkan", Toast.LENGTH_SHORT).show()
        }

        detailBinding.btnDetailTakePhoto.setOnClickListener { launchCameraCapture() }
        detailBinding.btnDetailPickGallery.setOnClickListener { launchGalleryPicker() }

        detailBinding.btnEditFromDetail.setOnClickListener {
            sheet.dismiss()
            showAddTransactionDialog(currentTx)
        }

        detailBinding.btnDeleteFromDetail.setOnClickListener {
            confirmDeleteTransaction(currentTx) {
                sheet.dismiss()
            }
        }
        detailBinding.btnCloseDetail.setOnClickListener { sheet.dismiss() }
        detailBinding.btnDoneDetail.setOnClickListener { sheet.dismiss() }

        captureActiveDialogDraft = null
        activeDialog = sheet

        sheet.setOnDismissListener {
            pendingDetailTxId = null
            onPhotoSelectedCallback = null
            if (activeDialog === sheet) {
                activeDialog = null
            }
            if (!isDismissingForConfigChange &&
                uiDraftViewModel.activeDashboardDialog is UiDraftViewModel.DashboardDialogDraft.TransactionDetail
            ) {
                uiDraftViewModel.activeDashboardDialog = null
            }
        }

        sheet.show()
    }

    private fun showSetupBudgetDialog(
        restoringDraft: UiDraftViewModel.DashboardDialogDraft.SetupBudget? = null
    ) {
        val context = requireContext()
        val sheetBinding = DialogSetupBudgetBinding.inflate(layoutInflater)
        val sheet = android.app.Dialog(context, R.style.ThemeOverlay_KosSaku_FullScreenDialog)
        sheet.setContentView(sheetBinding.root)
        sheet.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        val colorPrimary = ContextCompat.getColor(context, R.color.primary)
        val colorWarnText = ContextCompat.getColor(context, R.color.ks_warn_text)
        val colorDanger = ContextCompat.getColor(context, R.color.expense_red)

        val existing = viewModel.latestBudget.value
        val defaultPickedDate = if (existing != null && DateUtils.getDaysUntil(existing.nextPayday) >= 1) {
            existing.nextPayday
        } else {
            DateUtils.addDaysFrom(14)
        }

        val draft = restoringDraft ?: UiDraftViewModel.DashboardDialogDraft.SetupBudget(
            selectedCycleType = existing?.cycleType ?: CycleType.BULANAN,
            selectedWeekday = if (existing?.cycleType == CycleType.MINGGUAN) {
                existing.paydayDay.coerceIn(1, 7)
            } else {
                1
            },
            pickedCustomDateMillis = defaultPickedDate,
            expandedCategoryName = null,
            budgetText = existing?.let { CurrencyFormatter.formatPlainNumber(it.totalBudget) }.orEmpty(),
            currentBalanceText = existing?.let {
                CurrencyFormatter.formatPlainNumber(viewModel.liveTotalMoney.value ?: it.currentBalance)
            }.orEmpty(),
            brankasText = existing?.takeIf { it.brankasAmount > 0.0 }
                ?.let { CurrencyFormatter.formatPlainNumber(it.brankasAmount) }.orEmpty(),
            fixedCostText = existing?.takeIf { it.fixedCostAmount > 0.0 }
                ?.let { CurrencyFormatter.formatPlainNumber(it.fixedCostAmount) }.orEmpty(),
            paydayText = when (existing?.cycleType) {
                CycleType.BULANAN -> existing.paydayDay.coerceIn(1, 31).toString()
                else -> "1"
            },
            customIntervalText = when (existing?.cycleType) {
                CycleType.DUA_MINGGUAN -> "14"
                CycleType.MINGGUAN -> "7"
                CycleType.CUSTOM -> existing.cycleIntervalDays.coerceAtLeast(1).toString()
                else -> "10"
            }
        )
        uiDraftViewModel.activeDashboardDialog = draft

        var selectedCycleType = draft.selectedCycleType
        var selectedWeekday = draft.selectedWeekday
        var pickedCustomDateMillis = if (draft.pickedCustomDateMillis > 0L) {
            draft.pickedCustomDateMillis
        } else {
            defaultPickedDate
        }

        fun computeNextPaydayPreview(): Long {
            return when (selectedCycleType) {
                CycleType.MINGGUAN -> DateUtils.getNextWeeklyPayday(selectedWeekday)
                CycleType.DUA_MINGGUAN, CycleType.CUSTOM -> pickedCustomDateMillis
                else -> {
                    val day = sheetBinding.etPayday.text?.toString()?.toIntOrNull()?.coerceIn(1, 31) ?: 1
                    DateUtils.getNextPayday(day)
                }
            }
        }

        fun updateLiveSimulation() {
            val nextPayday = computeNextPaydayPreview()
            val daysLeft = DateUtils.getDaysUntil(nextPayday).coerceAtLeast(1)

            sheetBinding.tvPickedNextDate.text = DateUtils.formatDateWithDay(pickedCustomDateMillis)
            sheetBinding.tvNextPaydayPreview.text =
                "Kiriman berikutnya: ${DateUtils.formatDateWithDay(nextPayday)} ($daysLeft hari lagi)"

            val interval = sheetBinding.etCustomInterval.text?.toString()?.toIntOrNull()?.coerceAtLeast(1) ?: 10
            val scheduleSummaryPrefix = when (selectedCycleType) {
                CycleType.MINGGUAN -> "Mingguan • ${DateUtils.getDayOfWeekName(selectedWeekday)}"
                CycleType.DUA_MINGGUAN -> "2 Mingguan • $daysLeft hr"
                CycleType.CUSTOM -> "Tiap $interval Hari • $daysLeft hr"
                else -> {
                    val day = sheetBinding.etPayday.text?.toString()?.toIntOrNull()?.coerceIn(1, 31) ?: 1
                    "Bulanan • Tgl $day ($daysLeft hr)"
                }
            }
            sheetBinding.tvSummarySchedule.text = scheduleSummaryPrefix

            val periodicBudget = CurrencyFormatter.parsePlainNumber(sheetBinding.etBudget.text?.toString()) ?: 0.0
            val rawCurrent = CurrencyFormatter.parsePlainNumber(sheetBinding.etCurrentBalance.text?.toString())
            val effectiveCurrent = rawCurrent ?: periodicBudget
            val brankas = CurrencyFormatter.parsePlainNumber(sheetBinding.etBrankas.text?.toString()) ?: 0.0
            val fixedCost = CurrencyFormatter.parsePlainNumber(sheetBinding.etFixedCost.text?.toString()) ?: 0.0
            val protectedTotal = brankas + fixedCost

            sheetBinding.tvProtectedSummary.text = if (protectedTotal > 0.0) {
                "Diamankan ${CurrencyFormatter.format(protectedTotal)}"
            } else {
                "Opsional"
            }

            if (periodicBudget <= 0.0 && (rawCurrent == null || rawCurrent <= 0.0)) {
                sheetBinding.tvPreviewBadge.text = "Siap Diatur"
                sheetBinding.tvPreviewBadge.setTextColor(colorPrimary)
                sheetBinding.tvPreviewDaily.text = "Rp 0 / hari"
                sheetBinding.tvPreviewDaily.setTextColor(colorPrimary)
                sheetBinding.tvPreviewDetail.text =
                    "Isi nominal kiriman untuk melihat simulasi"
                return
            }

            if (protectedTotal > effectiveCurrent) {
                sheetBinding.tvPreviewBadge.text = "Melebihi Saldo"
                sheetBinding.tvPreviewBadge.setTextColor(colorDanger)
                sheetBinding.tvPreviewDaily.text = "Periksa Dana Kunci"
                sheetBinding.tvPreviewDaily.setTextColor(colorDanger)
                sheetBinding.tvPreviewDetail.text =
                    "Brankas + biaya tetap melebihi uang sekarang"
                return
            }

            val usableNow = (effectiveCurrent - protectedTotal).coerceAtLeast(0.0)
            val dailyAllowance = usableNow / daysLeft
            val previewStatus = BudgetCalculator.determineStatus(
                remainingAllowance = dailyAllowance,
                sisaUang = usableNow
            )

            val statusColor = when (previewStatus) {
                FinancialStatus.SULTAN -> colorPrimary
                FinancialStatus.WASPADA -> colorWarnText
                FinancialStatus.DARURAT -> colorDanger
            }
            sheetBinding.tvPreviewBadge.text = previewStatus.label
            sheetBinding.tvPreviewBadge.setTextColor(statusColor)
            sheetBinding.tvPreviewDaily.text = "${CurrencyFormatter.format(dailyAllowance)} / hari"
            sheetBinding.tvPreviewDaily.setTextColor(statusColor)
            val remainingPool = (usableNow - dailyAllowance).coerceAtLeast(0.0)
            sheetBinding.tvPreviewDetail.text = if (daysLeft > 1) {
                "Sisa uang saku ${CurrencyFormatter.format(remainingPool)} (${daysLeft - 1} hr berikut)"
            } else {
                "Siap pakai ${CurrencyFormatter.format(usableNow)} untuk hari ini"
            }
        }

        fun updateCycleScheduleUI() {
            sheetBinding.layoutMonthlySchedule.visibility =
                if (selectedCycleType == CycleType.BULANAN) View.VISIBLE else View.GONE
            sheetBinding.layoutWeeklySchedule.visibility =
                if (selectedCycleType == CycleType.MINGGUAN) View.VISIBLE else View.GONE
            sheetBinding.layoutDatePickerSchedule.visibility =
                if (selectedCycleType == CycleType.DUA_MINGGUAN || selectedCycleType == CycleType.CUSTOM) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
            sheetBinding.layoutCustomIntervalRow.visibility =
                if (selectedCycleType == CycleType.CUSTOM) View.VISIBLE else View.GONE

            when (selectedCycleType) {
                CycleType.BULANAN -> {
                    sheetBinding.tvPeriodicBudgetLabel.text = "Uang Kiriman Bulanan"
                    sheetBinding.tvPeriodicBudgetSub.text = "Per bulan"
                }
                CycleType.DUA_MINGGUAN -> {
                    sheetBinding.tvPeriodicBudgetLabel.text = "Uang Kiriman 2 Mingguan"
                    sheetBinding.tvPeriodicBudgetSub.text = "Per 2 minggu"
                }
                CycleType.MINGGUAN -> {
                    sheetBinding.tvPeriodicBudgetLabel.text = "Uang Kiriman Mingguan"
                    sheetBinding.tvPeriodicBudgetSub.text = "Per minggu"
                }
                else -> {
                    sheetBinding.tvPeriodicBudgetLabel.text = "Jumlah Uang Kiriman"
                    sheetBinding.tvPeriodicBudgetSub.text = "Per siklus"
                }
            }
            updateLiveSimulation()
        }

        if (existing != null) {
            sheetBinding.tvSheetTitle.text = "Edit Uang & Siklus"
            sheetBinding.cardQuickIncomeShortcut.visibility = View.VISIBLE
            sheetBinding.cardQuickIncomeShortcut.setOnClickListener {
                sheet.dismiss()
                showAddTransactionDialog(editing = null, defaultIsExpense = false)
            }
        }
        if (draft.budgetText.isNotEmpty()) sheetBinding.etBudget.setText(draft.budgetText)
        if (draft.currentBalanceText.isNotEmpty()) sheetBinding.etCurrentBalance.setText(draft.currentBalanceText)
        if (draft.brankasText.isNotEmpty()) sheetBinding.etBrankas.setText(draft.brankasText)
        if (draft.fixedCostText.isNotEmpty()) sheetBinding.etFixedCost.setText(draft.fixedCostText)
        sheetBinding.etPayday.setText(draft.paydayText)
        sheetBinding.etCustomInterval.setText(draft.customIntervalText)

        when (selectedCycleType) {
            CycleType.DUA_MINGGUAN -> sheetBinding.chipCycleDuaMingguan.isChecked = true
            CycleType.MINGGUAN -> sheetBinding.chipCycleMingguan.isChecked = true
            CycleType.CUSTOM -> sheetBinding.chipCycleCustom.isChecked = true
            else -> sheetBinding.chipCycleBulanan.isChecked = true
        }
        when (selectedWeekday) {
            1 -> sheetBinding.chipDaySenin.isChecked = true
            2 -> sheetBinding.chipDaySelasa.isChecked = true
            3 -> sheetBinding.chipDayRabu.isChecked = true
            4 -> sheetBinding.chipDayKamis.isChecked = true
            5 -> sheetBinding.chipDayJumat.isChecked = true
            6 -> sheetBinding.chipDaySabtu.isChecked = true
            7 -> sheetBinding.chipDayMinggu.isChecked = true
        }

        CurrencyFormatter.attachThousandSeparator(sheetBinding.etBudget) {
            draft.budgetText = sheetBinding.etBudget.text?.toString().orEmpty()
            updateLiveSimulation()
        }
        CurrencyFormatter.attachThousandSeparator(sheetBinding.etCurrentBalance) {
            draft.currentBalanceText = sheetBinding.etCurrentBalance.text?.toString().orEmpty()
            updateLiveSimulation()
        }
        CurrencyFormatter.attachThousandSeparator(sheetBinding.etBrankas) {
            draft.brankasText = sheetBinding.etBrankas.text?.toString().orEmpty()
            updateLiveSimulation()
        }
        CurrencyFormatter.attachThousandSeparator(sheetBinding.etFixedCost) {
            draft.fixedCostText = sheetBinding.etFixedCost.text?.toString().orEmpty()
            updateLiveSimulation()
        }

        sheetBinding.etPayday.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                draft.paydayText = s?.toString().orEmpty()
                updateLiveSimulation()
            }
        })

        sheetBinding.etCustomInterval.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                draft.customIntervalText = s?.toString().orEmpty()
                updateLiveSimulation()
            }
        })

        updateCycleScheduleUI()

        UiMotion.attachPressBounce(
            sheetBinding.btnSameAsBudget,
            sheetBinding.btnSaveBudget,
            sheetBinding.btnCancelBudget
        )

        sheetBinding.chipGroupCycle.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                selectedCycleType = when (checkedIds[0]) {
                    R.id.chipCycleDuaMingguan -> {
                        if (DateUtils.getDaysUntil(pickedCustomDateMillis) < 1) {
                            pickedCustomDateMillis = DateUtils.addDaysFrom(14)
                        }
                        CycleType.DUA_MINGGUAN
                    }
                    R.id.chipCycleMingguan -> CycleType.MINGGUAN
                    R.id.chipCycleCustom -> {
                        val interval = sheetBinding.etCustomInterval.text?.toString()?.toIntOrNull()?.coerceAtLeast(1) ?: 10
                        if (existing?.cycleType != CycleType.CUSTOM) {
                            pickedCustomDateMillis = DateUtils.addDaysFrom(interval)
                        }
                        CycleType.CUSTOM
                    }
                    else -> CycleType.BULANAN
                }
                draft.selectedCycleType = selectedCycleType
                draft.pickedCustomDateMillis = pickedCustomDateMillis
                updateCycleScheduleUI()
            }
        }

        sheetBinding.chipGroupWeekday.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                selectedWeekday = when (checkedIds[0]) {
                    R.id.chipDaySenin -> 1
                    R.id.chipDaySelasa -> 2
                    R.id.chipDayRabu -> 3
                    R.id.chipDayKamis -> 4
                    R.id.chipDayJumat -> 5
                    R.id.chipDaySabtu -> 6
                    R.id.chipDayMinggu -> 7
                    else -> 1
                }
                draft.selectedWeekday = selectedWeekday
                updateLiveSimulation()
            }
        }

        sheetBinding.chipDate1.setOnClickListener { sheetBinding.etPayday.setText("1") }
        sheetBinding.chipDate5.setOnClickListener { sheetBinding.etPayday.setText("5") }
        sheetBinding.chipDate10.setOnClickListener { sheetBinding.etPayday.setText("10") }
        sheetBinding.chipDate25.setOnClickListener { sheetBinding.etPayday.setText("25") }
        sheetBinding.chipDate31.setOnClickListener { sheetBinding.etPayday.setText("31") }

        sheetBinding.chipOffset3.setOnClickListener {
            pickedCustomDateMillis = DateUtils.addDaysFrom(3)
            draft.pickedCustomDateMillis = pickedCustomDateMillis
            updateLiveSimulation()
        }
        sheetBinding.chipOffset7.setOnClickListener {
            pickedCustomDateMillis = DateUtils.addDaysFrom(7)
            draft.pickedCustomDateMillis = pickedCustomDateMillis
            updateLiveSimulation()
        }
        sheetBinding.chipOffset10.setOnClickListener {
            pickedCustomDateMillis = DateUtils.addDaysFrom(10)
            draft.pickedCustomDateMillis = pickedCustomDateMillis
            updateLiveSimulation()
        }
        sheetBinding.chipOffset14.setOnClickListener {
            pickedCustomDateMillis = DateUtils.addDaysFrom(14)
            draft.pickedCustomDateMillis = pickedCustomDateMillis
            updateLiveSimulation()
        }

        sheetBinding.cardPickNextDate.setOnClickListener {
            val utcZone = TimeZone.getTimeZone("UTC")
            val localTomorrow = Calendar.getInstance().apply {
                timeInMillis = DateUtils.addDaysFrom(1)
            }
            val tomorrowUtcMillis = Calendar.getInstance(utcZone).apply {
                clear()
                set(
                    localTomorrow.get(Calendar.YEAR),
                    localTomorrow.get(Calendar.MONTH),
                    localTomorrow.get(Calendar.DAY_OF_MONTH)
                )
            }.timeInMillis

            val localSelected = Calendar.getInstance().apply {
                timeInMillis = pickedCustomDateMillis
            }
            val selectedUtcMillis = Calendar.getInstance(utcZone).apply {
                clear()
                set(
                    localSelected.get(Calendar.YEAR),
                    localSelected.get(Calendar.MONTH),
                    localSelected.get(Calendar.DAY_OF_MONTH)
                )
            }.timeInMillis

            val constraints = CalendarConstraints.Builder()
                .setStart(tomorrowUtcMillis)
                .setValidator(DateValidatorPointForward.from(tomorrowUtcMillis))
                .build()

            val picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Pilih Tanggal Kiriman Berikutnya")
                .setSelection(maxOf(selectedUtcMillis, tomorrowUtcMillis))
                .setCalendarConstraints(constraints)
                .build()

            picker.addOnPositiveButtonClickListener { utcSelection ->
                val utcCal = Calendar.getInstance(utcZone).apply {
                    timeInMillis = utcSelection
                }
                val chosenLocal = Calendar.getInstance().apply {
                    set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                    set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                    set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                pickedCustomDateMillis = chosenLocal.timeInMillis
                draft.pickedCustomDateMillis = pickedCustomDateMillis
                updateLiveSimulation()
            }

            picker.show(parentFragmentManager, "next_payday_picker")
        }

        fun fillNominal(amount: Double) {
            val formatted = CurrencyFormatter.formatPlainNumber(amount)
            sheetBinding.etBudget.setText(formatted)
            sheetBinding.etBudget.setSelection(formatted.length)
        }
        sheetBinding.chipNom500k.setOnClickListener { fillNominal(500_000.0) }
        sheetBinding.chipNom1m.setOnClickListener { fillNominal(1_000_000.0) }
        sheetBinding.chipNom15m.setOnClickListener { fillNominal(1_500_000.0) }
        sheetBinding.chipNom2m.setOnClickListener { fillNominal(2_000_000.0) }
        sheetBinding.chipNom3m.setOnClickListener { fillNominal(3_000_000.0) }

        sheetBinding.btnSameAsBudget.setOnClickListener {
            val periodic = CurrencyFormatter.parsePlainNumber(sheetBinding.etBudget.text?.toString())
            if (periodic != null && periodic > 0) {
                val formatted = CurrencyFormatter.formatPlainNumber(periodic)
                sheetBinding.etCurrentBalance.setText(formatted)
                sheetBinding.etCurrentBalance.setSelection(formatted.length)
            } else {
                sheetBinding.etBudget.requestFocus()
                Toast.makeText(context, "Isi nominal kiriman terlebih dahulu", Toast.LENGTH_SHORT).show()
            }
        }

        sheetBinding.btnCloseSheet.setOnClickListener { sheet.dismiss() }
        sheetBinding.btnCancelBudget.setOnClickListener { sheet.dismiss() }

        sheetBinding.btnSaveBudget.setOnClickListener {
            val periodicBudget = CurrencyFormatter.parsePlainNumber(sheetBinding.etBudget.text?.toString()) ?: 0.0
            if (periodicBudget <= 0.0) {
                Toast.makeText(context, "Masukkan jumlah uang tiap kiriman", Toast.LENGTH_SHORT).show()
                sheetBinding.etBudget.requestFocus()
                return@setOnClickListener
            }

            var savedPaydayDay = 1
            var savedIntervalDays = 30
            when (selectedCycleType) {
                CycleType.BULANAN -> {
                    val day = sheetBinding.etPayday.text?.toString()?.toIntOrNull() ?: 0
                    if (day !in 1..31) {
                        Toast.makeText(context, "Masukkan tanggal antara 1 sampai 31", Toast.LENGTH_SHORT).show()
                        sheetBinding.etPayday.requestFocus()
                        return@setOnClickListener
                    }
                    savedPaydayDay = day
                    savedIntervalDays = 30
                }
                CycleType.MINGGUAN -> {
                    savedPaydayDay = selectedWeekday
                    savedIntervalDays = 7
                }
                CycleType.DUA_MINGGUAN -> {
                    savedPaydayDay = 1
                    savedIntervalDays = 14
                }
                CycleType.CUSTOM -> {
                    val interval = sheetBinding.etCustomInterval.text?.toString()?.toIntOrNull() ?: 0
                    if (interval !in 1..365) {
                        Toast.makeText(context, "Masukkan siklus antara 1 - 365 hari", Toast.LENGTH_SHORT).show()
                        sheetBinding.etCustomInterval.requestFocus()
                        return@setOnClickListener
                    }
                    savedPaydayDay = 1
                    savedIntervalDays = interval
                }
            }

            val rawCurrent = CurrencyFormatter.parsePlainNumber(sheetBinding.etCurrentBalance.text?.toString())
            val currentBalance = rawCurrent ?: periodicBudget
            val brankas = CurrencyFormatter.parsePlainNumber(sheetBinding.etBrankas.text?.toString()) ?: 0.0
            val fixedCost = CurrencyFormatter.parsePlainNumber(sheetBinding.etFixedCost.text?.toString()) ?: 0.0

            if (currentBalance < 0.0) {
                Toast.makeText(context, "Masukkan nominal yang valid", Toast.LENGTH_SHORT).show()
                sheetBinding.etCurrentBalance.requestFocus()
                return@setOnClickListener
            }

            if (brankas + fixedCost > currentBalance) {
                Toast.makeText(
                    context,
                    "Brankas + biaya tetap tidak boleh melebihi uang yang ada sekarang",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }

            val nextPayday = computeNextPaydayPreview()
            viewModel.saveBudget(
                totalBudget = periodicBudget,
                currentBalance = currentBalance,
                brankasAmount = brankas,
                fixedCostAmount = fixedCost,
                cycleType = selectedCycleType,
                paydayDay = savedPaydayDay,
                cycleIntervalDays = savedIntervalDays,
                nextPayday = nextPayday
            )

            Toast.makeText(context, "Pengaturan berhasil disimpan", Toast.LENGTH_SHORT).show()
            sheet.dismiss()
        }

        captureActiveDialogDraft = {
            draft.selectedCycleType = selectedCycleType
            draft.selectedWeekday = selectedWeekday
            draft.pickedCustomDateMillis = pickedCustomDateMillis
            draft.expandedCategoryName = null
            draft.budgetText = sheetBinding.etBudget.text?.toString().orEmpty()
            draft.currentBalanceText = sheetBinding.etCurrentBalance.text?.toString().orEmpty()
            draft.brankasText = sheetBinding.etBrankas.text?.toString().orEmpty()
            draft.fixedCostText = sheetBinding.etFixedCost.text?.toString().orEmpty()
            draft.paydayText = sheetBinding.etPayday.text?.toString().orEmpty()
            draft.customIntervalText = sheetBinding.etCustomInterval.text?.toString().orEmpty()
        }
        activeDialog = sheet

        sheet.setOnDismissListener {
            if (activeDialog === sheet) {
                activeDialog = null
                captureActiveDialogDraft = null
            }
            if (!isDismissingForConfigChange &&
                uiDraftViewModel.activeDashboardDialog is UiDraftViewModel.DashboardDialogDraft.SetupBudget
            ) {
                uiDraftViewModel.activeDashboardDialog = null
            }
        }

        sheet.show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        UiMotion.stopGentlePulse(_binding?.btnHeroSetupCta)
        if (activeDialog?.isShowing == true) {
            captureActiveDialogDraft?.invoke()
            isDismissingForConfigChange = true
            activeDialog?.dismiss()
            isDismissingForConfigChange = false
        }
        activeDialog = null
        captureActiveDialogDraft = null
        onPhotoSelectedCallback = null
        leftoverDialog?.dismiss()
        leftoverDialog = null
        _binding = null
    }

    companion object {
        private const val KEY_PENDING_CAMERA_PATH = "pending_camera_path"
        private const val KEY_PENDING_DETAIL_TX_ID = "pending_detail_tx_id"
        private const val PREFS_DASHBOARD_UI = "kossaku_dashboard_ui"
        private const val KEY_BALANCE_MASKED = "balance_masked"
    }
}
