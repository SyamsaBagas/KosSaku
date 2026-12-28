package com.bumbuhabang.kossaku.ui.dashboard

import android.Manifest
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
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
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.transition.TransitionManager
import coil.dispose
import coil.load
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.local.CategoryTotal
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
import com.bumbuhabang.kossaku.databinding.ItemCategoryBreakdownBinding
import com.bumbuhabang.kossaku.ui.PageTransitionNavigator
import com.bumbuhabang.kossaku.ui.UiDraftViewModel
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.ui.auth.AuthActivity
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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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
    private lateinit var transactionAdapter: TransactionAdapter

    private var pendingCameraFile: File? = null
    private var pendingDetailTxId: Long? = null
    private var onPhotoSelectedCallback: ((String) -> Unit)? = null
    private var pendingReminderSchedule: Pair<Int, Int>? = null

    private var allTransactionsCache: List<Transaction> = emptyList()
    private var selectedTxFilter: String = "all"
    private var selectedTxPeriod: String = "all"
    private var txSearchQuery: String = ""
    private var showAllTransactions: Boolean = true
    private var currentDashboardTab: DashboardTab = DashboardTab.TRANSAKSI
    private var isBalanceMasked: Boolean = false
    private var leftoverDialog: androidx.appcompat.app.AlertDialog? = null
    private var activeDialog: android.app.Dialog? = null
    private var captureActiveDialogDraft: (() -> Unit)? = null
    private var isDismissingForConfigChange: Boolean = false

    private enum class DashboardTab {
        INSIGHT, TRANSAKSI, RIWAYAT
    }

    private val backFromSubViewCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            switchDashboardTab(DashboardTab.TRANSAKSI)
        }
    }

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

    private enum class SheetCategory {
        SCHEDULE, BUDGET, CURRENT, PROTECTED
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
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backFromSubViewCallback)

        currentDashboardTab = DashboardTab.entries.getOrElse(uiDraftViewModel.dashboardTabIndex) {
            DashboardTab.TRANSAKSI
        }
        selectedTxFilter = uiDraftViewModel.txFilter
        selectedTxPeriod = uiDraftViewModel.txPeriodFilter
        txSearchQuery = uiDraftViewModel.txSearchQuery
        showAllTransactions = uiDraftViewModel.showAllTransactions
        binding.layoutHistorySearchBox.visibility =
            if (uiDraftViewModel.isTxSearchVisible) View.VISIBLE else View.GONE

        setupRecyclerView()
        setupTransactionFilters()
        setupWalletScrollDots()
        renderProfileHeader()
        updateReminderIconState()
        updateBalanceVisibilityIcon()
        binding.fabAddExpense.isExtended = true
        setupScrollAwareFab()
        setupInteractiveAnimations()
        switchDashboardTab(currentDashboardTab, animateTransition = false)
        observeData()
        setupClickListeners()
        view.post { restorePendingDashboardDialog() }
    }

    private fun setupScrollAwareFab() {
        binding.scrollWondrHome.setOnScrollChangeListener(
            androidx.core.widget.NestedScrollView.OnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                val dy = scrollY - oldScrollY
                if (dy > 10 && scrollY > 36 && binding.fabAddExpense.isExtended) {
                    binding.fabAddExpense.shrink()
                } else if ((dy < -10 || scrollY <= 24) && !binding.fabAddExpense.isExtended) {
                    binding.fabAddExpense.extend()
                }
            }
        )
    }

    private fun setupInteractiveAnimations() {
        UiMotion.attachPressBounce(
            binding.cardStatusHero,
            binding.btnHeroSetupCta,
            binding.tvQuickEditBudget,
            binding.pillTopAllowance,
            binding.btnQuickActionExpense,
            binding.btnQuickActionIncome,
            binding.cardPortfolioBrankas,
            binding.cardDashedCycleInfo,
            binding.btnQuickAddIncome,
            binding.btnHeaderReminderGroup,
            binding.layoutProfileGreeting,
            binding.rowOnboardStep1,
            binding.rowOnboardStep2,
            binding.rowOnboardStep3,
            binding.btnEmptyInsightAction,
            binding.btnEmptyHistoryAction,
            binding.btnUseEmergencyBrankas,
            binding.fabAddExpense
        )
    }

    private fun renderProfileHeader() {
        val ctx = requireContext()
        val name = AppPreferences.getProfileName(ctx)
        val note = AppPreferences.getProfileNote(ctx)
        val photoPath = AppPreferences.getProfilePhotoPath(ctx)
        binding.tvProfileName.text = name
        if (note.isNotBlank()) {
            binding.tvProfileNote.text = note
            binding.tvProfileNote.visibility = View.VISIBLE
        } else {
            binding.tvProfileNote.visibility = View.GONE
        }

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

    private fun switchDashboardTab(tab: DashboardTab, animateTransition: Boolean = true) {
        val previousIndex = currentDashboardTab.ordinal
        currentDashboardTab = tab
        uiDraftViewModel.dashboardTabIndex = tab.ordinal
        backFromSubViewCallback.isEnabled = tab != DashboardTab.TRANSAKSI

        binding.scrollWondrHome.visibility = View.VISIBLE
        val subViews = listOf(
            binding.layoutModeInsight,
            binding.layoutModeTransaksi,
            binding.layoutWondrHistory
        )
        subViews.forEachIndexed { index, view ->
            view.animate().cancel()
            view.translationX = 0f
            view.alpha = 1f
            view.visibility = if (index == tab.ordinal) View.VISIBLE else View.GONE
        }

        if (animateTransition && previousIndex != tab.ordinal && binding.root.isLaidOut) {
            val activeView = subViews[tab.ordinal]
            val offsetPx = 24f * resources.displayMetrics.density *
                if (tab.ordinal > previousIndex) 1f else -1f
            activeView.translationX = offsetPx
            activeView.alpha = 0f
            activeView.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(220L)
                .setInterpolator(PathInterpolator(0.22f, 1f, 0.36f, 1f))
                .start()
        }

        binding.segmentedDashboardTabs.setSelectedIndex(
            tab.ordinal,
            animate = binding.segmentedDashboardTabs.isLaidOut
        )

        if (tab == DashboardTab.INSIGHT) {
            binding.barChartDailyExpense.post {
                if (_binding != null) binding.barChartDailyExpense.playEntranceAnimation()
            }
            binding.donutCategoryChart.post {
                if (_binding != null) binding.donutCategoryChart.playEntranceAnimation()
            }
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

    private fun setupTransactionFilters() {
        binding.etSearchTransactions.setText(txSearchQuery)
        val initialPeriodChipId = when (selectedTxPeriod) {
            "today" -> R.id.chipPeriodToday
            "week" -> R.id.chipPeriodWeek
            "cycle" -> R.id.chipPeriodCycle
            else -> R.id.chipPeriodAll
        }
        binding.chipGroupTxPeriod.check(initialPeriodChipId)

        val initialChipId = when (selectedTxFilter) {
            "makan" -> R.id.chipFilterMakan
            "jajan" -> R.id.chipFilterJajan
            "transport" -> R.id.chipFilterTransport
            "laundry" -> R.id.chipFilterLaundry
            "pulsa" -> R.id.chipFilterPulsa
            "tabungan" -> R.id.chipFilterTabungan
            "income" -> R.id.chipFilterIncome
            "lainnya" -> R.id.chipFilterLainnya
            else -> R.id.chipFilterAll
        }
        binding.chipGroupTxFilter.check(initialChipId)

        binding.chipGroupTxPeriod.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedTxPeriod = when (checkedIds.firstOrNull()) {
                R.id.chipPeriodToday -> "today"
                R.id.chipPeriodWeek -> "week"
                R.id.chipPeriodCycle -> "cycle"
                else -> "all"
            }
            uiDraftViewModel.txPeriodFilter = selectedTxPeriod
            renderFilteredTransactions()
        }

        binding.etSearchTransactions.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                txSearchQuery = s?.toString()?.trim().orEmpty()
                uiDraftViewModel.txSearchQuery = txSearchQuery
                renderFilteredTransactions()
            }
        })

        binding.chipGroupTxFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedTxFilter = when (checkedIds.firstOrNull()) {
                R.id.chipFilterMakan -> "makan"
                R.id.chipFilterJajan -> "jajan"
                R.id.chipFilterTransport -> "transport"
                R.id.chipFilterLaundry -> "laundry"
                R.id.chipFilterPulsa -> "pulsa"
                R.id.chipFilterTabungan -> "tabungan"
                R.id.chipFilterIncome -> "income"
                R.id.chipFilterLainnya -> "lainnya"
                else -> "all"
            }
            uiDraftViewModel.txFilter = selectedTxFilter
            renderFilteredTransactions()
        }

        binding.tvToggleShowAll.paintFlags =
            binding.tvToggleShowAll.paintFlags or Paint.UNDERLINE_TEXT_FLAG

        binding.tvToggleShowAll.setOnClickListener {
            showAllTransactions = !showAllTransactions
            uiDraftViewModel.showAllTransactions = showAllTransactions
            renderFilteredTransactions()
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

    private fun renderFilteredTransactions() {
        val hasAny = allTransactionsCache.isNotEmpty()
        binding.layoutTransactionControls.visibility = if (hasAny) View.VISIBLE else View.GONE

        val todayStart = DateUtils.getStartOfDay()
        val weekStart = DateUtils.getStartOfWeek()
        val cycleStart = viewModel.latestBudget.value?.cycleStartAt?.takeIf { it > 0L }
            ?: DateUtils.getStartOfMonth()

        val filtered = allTransactionsCache.filter { tx ->
            val matchesPeriod = when (selectedTxPeriod) {
                "today" -> tx.date >= todayStart
                "week" -> tx.date >= weekStart
                "cycle" -> tx.date >= cycleStart
                else -> true
            }
            val matchesCategory = when (selectedTxFilter) {
                "all" -> true
                "income" -> !tx.isExpense
                else -> tx.isExpense && tx.category == selectedTxFilter
            }
            val matchesQuery = txSearchQuery.isBlank() ||
                tx.description.contains(txSearchQuery, ignoreCase = true) ||
                TransactionAdapter.getCategoryLabel(tx.category).contains(txSearchQuery, ignoreCase = true)
            matchesPeriod && matchesCategory && matchesQuery
        }

        val periodLabel = when (selectedTxPeriod) {
            "today" -> "Hari Ini"
            "week" -> "Minggu Ini"
            "cycle" -> "Siklus Ini"
            else -> "Semua Waktu"
        }
        val totalExpenseFiltered = filtered.asSequence().filter { it.isExpense }.sumOf { it.amount }
        val totalIncomeFiltered = filtered.asSequence().filter { !it.isExpense }.sumOf { it.amount }
        binding.tvHistoryRecapLabel.text = "Rekap $periodLabel (${filtered.size})"
        binding.tvHistoryRecapAmount.text = when {
            selectedTxFilter == "income" -> "Masuk +${CurrencyFormatter.format(totalIncomeFiltered)}"
            totalIncomeFiltered > 0.0 && selectedTxFilter == "all" ->
                "Keluar ${CurrencyFormatter.format(totalExpenseFiltered)} • +${formatCompactRupiah(totalIncomeFiltered)}"
            else -> "Keluar ${CurrencyFormatter.format(totalExpenseFiltered)}"
        }

        val visibleLimit = 10
        val displayList = if (showAllTransactions || filtered.size <= visibleLimit) {
            filtered
        } else {
            filtered.take(visibleLimit)
        }

        if (filtered.size > visibleLimit) {
            binding.tvToggleShowAll.visibility = View.VISIBLE
            binding.tvToggleShowAll.text = if (showAllTransactions) {
                "Ringkas"
            } else {
                "Lihat semua (${filtered.size})"
            }
        } else {
            binding.tvToggleShowAll.visibility = View.GONE
        }

        transactionAdapter.submitTransactions(displayList)
        val isEmpty = displayList.isEmpty()
        binding.rvRecentTransactions.visibility = if (isEmpty) View.GONE else View.VISIBLE
        binding.tvEmptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.btnEmptyHistoryAction.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.tvEmptyState.text = if (!hasAny) {
            getString(R.string.belum_ada_data)
        } else {
            "Tidak ada transaksi yang cocok dengan filter."
        }
        binding.btnEmptyHistoryAction.text = if (!hasAny) {
            "+ Catat Transaksi Pertama"
        } else {
            "Reset Filter & Pencarian"
        }
    }

    private fun renderCategoryBreakdown(items: List<CategoryTotal>) {
        val container = binding.layoutCategoryBreakdownList
        container.removeAllViews()

        val paletteRes = listOf(
            R.color.ks_chart_1,
            R.color.ks_chart_2,
            R.color.ks_chart_3,
            R.color.ks_chart_4,
            R.color.ks_chart_5,
            R.color.ks_chart_6
        )

        val total = items.sumOf { it.total }
        if (items.isEmpty() || total <= 0.0) {
            binding.cardCategoryBreakdown.visibility = View.GONE
            binding.donutCategoryChart.setSlices(emptyList())
            updateInsightEmptyVisibility()
            return
        }

        binding.cardCategoryBreakdown.visibility = View.VISIBLE
        UiMotion.animateCurrencyText(binding.tvDonutTotalValue, total)

        val topItems = items.take(6)
        val topFirst = topItems.first()
        val topPct = ((topFirst.total / total) * 100).toInt().coerceIn(0, 100)
        binding.tvTopCategorySummary.text =
            "Terbesar: ${TransactionAdapter.getCategoryLabel(topFirst.category)} ($topPct%)"

        val slices = topItems.mapIndexed { idx, cat ->
            val color = ContextCompat.getColor(requireContext(), paletteRes[idx % paletteRes.size])
            DonutChartView.Slice(cat.total, color)
        }
        binding.donutCategoryChart.setSlices(slices)

        topItems.forEachIndexed { idx, cat ->
            val rowBinding = ItemCategoryBreakdownBinding.inflate(layoutInflater, container, false)
            val pct = ((cat.total / total) * 100).toInt().coerceIn(0, 100)
            val dotColor = ContextCompat.getColor(requireContext(), paletteRes[idx % paletteRes.size])
            rowBinding.viewCategoryColorDot.backgroundTintList = ColorStateList.valueOf(dotColor)
            rowBinding.tvBreakdownCategory.text = TransactionAdapter.getCategoryLabel(cat.category)
            rowBinding.tvBreakdownValue.text = "${CurrencyFormatter.format(cat.total)} · $pct%"
            rowBinding.progressBreakdown.progress = 0
            container.addView(rowBinding.root)
            rowBinding.progressBreakdown.post {
                UiMotion.animateProgress(rowBinding.progressBreakdown, pct)
            }
        }
        updateInsightEmptyVisibility()
    }

    private fun renderDailyTrendChart() {
        val expenses = allTransactionsCache.filter { it.isExpense }
        val todayStart = DateUtils.getStartOfDay()
        val dayMillis = 24L * 60L * 60L * 1000L
        val windowStart = todayStart - 6L * dayMillis

        val hasAnyIn7Days = expenses.any { it.date >= windowStart }
        val hasAnyCycle = (viewModel.categoryBreakdown.value?.sumOf { it.total } ?: 0.0) > 0.0
        if (!hasAnyIn7Days && !hasAnyCycle) {
            binding.cardDailyTrend.visibility = View.GONE
            updateInsightEmptyVisibility()
            return
        }

        val dayNames = arrayOf("Min", "Sen", "Sel", "Rab", "Kam", "Jum", "Sab")
        val points = (6 downTo 0).map { offset ->
            val start = todayStart - offset * dayMillis
            val end = start + dayMillis - 1L
            val sum = expenses
                .asSequence()
                .filter { it.date in start..end }
                .sumOf { it.amount }
            val cal = Calendar.getInstance().apply { timeInMillis = start }
            val label = if (offset == 0) "Ini" else dayNames[cal.get(Calendar.DAY_OF_WEEK) - 1]
            DailyExpenseBarChartView.DayPoint(
                label = label,
                shortAmount = formatCompactAmount(sum),
                amount = sum,
                isToday = offset == 0
            )
        }

        val total7Days = points.sumOf { it.amount }
        val avgDaily = total7Days / 7.0
        val allowance = viewModel.jatahHarian.value ?: 0.0

        binding.cardDailyTrend.visibility = View.VISIBLE
        binding.tvDailyTrendAvgPill.text = "Rata-rata ${formatCompactRupiah(avgDaily)}/hr"
        binding.tvDailyTrendSubtitle.text = if (allowance > 0.0) {
            "Jatah harian ${CurrencyFormatter.format(allowance)}"
        } else {
            "Total 7 hari: ${CurrencyFormatter.format(total7Days)}"
        }
        binding.barChartDailyExpense.setData(points, allowance)
        updateInsightEmptyVisibility()
    }

    private fun updateInsightEmptyVisibility() {
        val showEmpty = binding.cardCategoryBreakdown.visibility != View.VISIBLE &&
            binding.cardDailyTrend.visibility != View.VISIBLE
        binding.tvInsightEmpty.visibility = if (showEmpty) View.VISIBLE else View.GONE
        binding.btnEmptyInsightAction.visibility = if (showEmpty) View.VISIBLE else View.GONE
        val hasBudget = viewModel.latestBudget.value != null
        binding.btnEmptyInsightAction.text = if (hasBudget) {
            "+ Catat Pengeluaran Pertama"
        } else {
            "Atur Uang Saku Dulu"
        }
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

    private fun formatCompactAmount(amount: Double): String {
        return when {
            amount >= 1_000_000.0 -> String.format(java.util.Locale("id", "ID"), "%.1fjt", amount / 1_000_000.0)
            amount >= 1_000.0 -> "${(amount / 1_000.0).toInt()}rb"
            amount > 0.0 -> amount.toInt().toString()
            else -> ""
        }
    }

    private fun formatCompactRupiah(amount: Double): String {
        val compact = formatCompactAmount(amount)
        return if (compact.isEmpty()) "Rp 0" else "Rp $compact"
    }

    private fun setupRecyclerView() {
        transactionAdapter = TransactionAdapter(
            onItemClick = { transaction -> showTransactionDetailSheet(transaction) },
            onDeleteClick = { transaction -> confirmDeleteTransaction(transaction) }
        )
        binding.rvRecentTransactions.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = transactionAdapter
            isNestedScrollingEnabled = false
        }
    }

    private fun confirmDeleteTransaction(transaction: Transaction, onDeleted: (() -> Unit)? = null) {
        val typeLabel = if (transaction.isExpense) "Pengeluaran" else "Pemasukan"
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Hapus $typeLabel")
            .setMessage("Hapus catatan \"${transaction.description}\" sebesar ${CurrencyFormatter.format(transaction.amount)}?")
            .setPositiveButton(R.string.hapus) { _, _ ->
                viewModel.deleteTransaction(transaction)
                onDeleted?.invoke()
                Toast.makeText(requireContext(), "$typeLabel dihapus", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.batal, null)
            .show()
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
                binding.tvCycleInfoBadge.text = "$cycleLabel • Kirim $nextDateStr ›"

                viewModel.calculateFinancials(budget)
            } else {
                viewModel.clearCalculatedStateForEmptyBudget()
                binding.cardWarningBanner.visibility = View.GONE
                binding.btnUseEmergencyBrankas.visibility = View.GONE
                binding.layoutStatusCard.setBackgroundResource(R.drawable.bg_status_card)
                binding.tvStatusLabel.text = "BELUM DIATUR"
                binding.tvStatusLabel.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.on_surface)
                )
                binding.tvCycleInfoBadge.text = "Ketuk untuk atur ›"
                binding.tvEstimasiBertahan.text = "Ketuk untuk atur uang saku"
                binding.tvStatusAdvice.text = getString(R.string.belum_atur_budget)
                renderSisaUangText()
                UiMotion.resetCurrencyTracking(binding.tvJatahHarian)
                UiMotion.resetCurrencyTracking(binding.tvHeroSurplus)
                UiMotion.resetCurrencyTracking(binding.tvBrankasInfo)
                binding.tvJatahHarian.text = "Rp 0"
                binding.tvHariKiriman.text = "Atur saku"
                binding.tvHeroSurplus.text = "Rp 0"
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
            updateInsightEmptyVisibility()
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
            renderDailyTrendChart()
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

        viewModel.categoryBreakdown.observe(viewLifecycleOwner) { breakdown ->
            renderCategoryBreakdown(breakdown)
        }

        viewModel.status.observe(viewLifecycleOwner) { status ->
            if (viewModel.latestBudget.value != null) {
                updateStatusCard(status)
            }
        }

        viewModel.allTransactions.observe(viewLifecycleOwner) { transactions ->
            allTransactionsCache = transactions
            if (transactions.isEmpty() && binding.scrollWondrHome.scrollY <= 24) {
                if (binding.fabAddExpense.isLaidOut) binding.fabAddExpense.extend()
                else binding.fabAddExpense.isExtended = true
            }
            renderOnboardingGuide()
            renderFilteredTransactions()
            renderDailyTrendChart()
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

        val choices = mutableListOf(
            LeftoverChoice.CARRY_TO_NEXT_DAY to "➕ Tambahkan semua ke jatah hari ini (+$amountText)",
            LeftoverChoice.SPREAD_EVENLY to
                "➗ Bagi rata ke ${offer.daysRemaining} hari tersisa (+${CurrencyFormatter.format(offer.perDayIfSpread)}/hari)",
            LeftoverChoice.TO_BRANKAS to "🔒 Simpan ke Brankas (tabungan)"
        )
        if (targets.isNotEmpty()) {
            choices += LeftoverChoice.TO_TARGET to "🎯 Tabung ke barang impian"
        }

        leftoverDialog?.dismiss()
        leftoverDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Jatah kemarin sisa $amountText 🎉\nMau dipakai untuk apa?")
            .setItems(choices.map { it.second }.toTypedArray()) { _, which ->
                leftoverDialog = null
                when (val choice = choices[which].first) {
                    LeftoverChoice.TO_TARGET -> showLeftoverTargetPicker(offer, targets)
                    else -> {
                        viewModel.applyLeftoverChoice(offer, choice)
                        val msg = when (choice) {
                            LeftoverChoice.CARRY_TO_NEXT_DAY -> "$amountText ditambahkan ke jatah hari ini"
                            LeftoverChoice.SPREAD_EVENLY -> "$amountText dibagi rata ke ${offer.daysRemaining} hari"
                            else -> "$amountText disimpan ke Brankas"
                        }
                        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNeutralButton("Nanti saja") { _, _ ->
                leftoverDialog = null
                viewModel.deferLeftover(offer)
            }
            .setCancelable(false)
            .show()
    }

    private fun showLeftoverTargetPicker(offer: LeftoverOffer, targets: List<SavingsTarget>) {
        val labels = targets.map { t ->
            "${t.name} (${CurrencyFormatter.format(t.savedAmount)} / ${CurrencyFormatter.format(t.targetAmount)})"
        }.toTypedArray()
        leftoverDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Tabung ${CurrencyFormatter.format(offer.amount)} ke…")
            .setItems(labels) { _, which ->
                leftoverDialog = null
                val target = targets[which]
                viewModel.applyLeftoverChoice(offer, LeftoverChoice.TO_TARGET, target)
                Toast.makeText(
                    requireContext(),
                    "${CurrencyFormatter.format(offer.amount)} ditabung ke ${target.name}",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("Kembali") { _, _ ->
                leftoverDialog = null
                showLeftoverDialog(offer)
            }
            .setCancelable(false)
            .show()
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
        if (viewModel.latestBudget.value == null) {
            UiMotion.resetCurrencyTracking(binding.tvHeroSurplus)
            binding.tvHeroSurplus.text = "Rp 0"
            return
        }
        UiMotion.animateCurrencyText(binding.tvHeroSurplus, remaining)
    }

    private fun updateStatusCard(status: FinancialStatus) {
        binding.tvStatusLabel.text = status.label
        binding.tvStatusAdvice.text = status.advice

        val bgRes = when (status) {
            FinancialStatus.SULTAN -> R.drawable.bg_status_card
            FinancialStatus.WASPADA -> R.drawable.bg_status_waspada
            FinancialStatus.DARURAT -> R.drawable.bg_status_darurat
        }
        binding.layoutStatusCard.setBackgroundResource(bgRes)

        val badgeTextColor = when (status) {
            FinancialStatus.DARURAT -> R.color.expense_red
            FinancialStatus.WASPADA -> R.color.warning_text
            FinancialStatus.SULTAN -> R.color.on_surface
        }
        binding.tvStatusLabel.setTextColor(ContextCompat.getColor(requireContext(), badgeTextColor))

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
        binding.fabAddExpense.setOnClickListener { showAddTransactionDialog(null) }
        binding.btnQuickActionExpense.setOnClickListener {
            showAddTransactionDialog(editing = null, defaultIsExpense = true)
        }
        binding.btnQuickActionIncome.setOnClickListener {
            showAddTransactionDialog(editing = null, defaultIsExpense = false)
        }
        binding.btnQuickAddIncome.setOnClickListener {
            showAddTransactionDialog(editing = null, defaultIsExpense = false)
        }
        binding.cardStatusHero.setOnClickListener { showSetupBudgetDialog() }
        binding.btnHeroSetupCta.setOnClickListener { showSetupBudgetDialog() }
        binding.cardDashedCycleInfo.setOnClickListener { showSetupBudgetDialog() }
        binding.pillTopAllowance.setOnClickListener { showSetupBudgetDialog() }
        binding.layoutProfileGreeting.setOnClickListener { showSettingsDialog() }
        binding.tvQuickEditBudget.setOnClickListener { showSetupBudgetDialog() }
        binding.btnToggleBalanceVisibility.setOnClickListener { toggleBalanceMasked() }

        binding.rowOnboardStep1.setOnClickListener { showSetupBudgetDialog() }
        binding.rowOnboardStep2.setOnClickListener { showAddTransactionDialog(null) }
        binding.rowOnboardStep3.setOnClickListener {
            navigateToTopLevelTab(R.id.nav_menu)
        }
        binding.btnDismissOnboarding.setOnClickListener {
            AppPreferences.setOnboardingDismissed(requireContext(), true)
            renderOnboardingGuide()
        }

        binding.btnEmptyInsightAction.setOnClickListener {
            if (viewModel.latestBudget.value == null) {
                showSetupBudgetDialog()
            } else {
                showAddTransactionDialog(editing = null, defaultIsExpense = true)
            }
        }
        binding.btnEmptyHistoryAction.setOnClickListener {
            if (allTransactionsCache.isEmpty()) {
                showAddTransactionDialog(null)
            } else {
                binding.etSearchTransactions.setText("")
                binding.chipGroupTxPeriod.check(R.id.chipPeriodAll)
                binding.chipGroupTxFilter.check(R.id.chipFilterAll)
            }
        }

        binding.cardPortfolioBrankas.setOnClickListener {
            navigateToTopLevelTab(R.id.nav_brankas)
        }

        binding.segmentedDashboardTabs.setOnSegmentSelectedListener { index ->
            DashboardTab.entries.getOrNull(index)?.let { selectedTab ->
                if (selectedTab != currentDashboardTab) {
                    switchDashboardTab(selectedTab, animateTransition = true)
                }
            }
        }

        binding.scrollWondrHome.setHorizontalSwipeHandler(
            canSwipe = { direction ->
                (currentDashboardTab.ordinal + direction) in DashboardTab.entries.indices
            },
            onSwipe = { direction ->
                DashboardTab.entries.getOrNull(currentDashboardTab.ordinal + direction)?.let { targetTab ->
                    switchDashboardTab(targetTab, animateTransition = true)
                }
            }
        )

        binding.btnToggleSearchHistory.setOnClickListener {
            val isShown = binding.layoutHistorySearchBox.visibility == View.VISIBLE
            binding.layoutHistorySearchBox.visibility = if (isShown) View.GONE else View.VISIBLE
            uiDraftViewModel.isTxSearchVisible = !isShown
            if (!isShown) {
                binding.etSearchTransactions.requestFocus()
            } else {
                binding.etSearchTransactions.setText("")
            }
        }
        binding.btnFilterExportHistory.setOnClickListener { showExportReportDialog() }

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

    private fun showDailyReminderDialog() {
        val ctx = requireContext()
        val enabled = ReminderScheduler.isEnabled(ctx)
        val hour = ReminderScheduler.getHour(ctx)
        val minute = ReminderScheduler.getMinute(ctx)
        val formatted = ReminderScheduler.formatTime(hour, minute)

        val message = if (enabled) {
            "Pengingat harian aktif setiap pukul $formatted untuk mengingatkanmu mencatat pengeluaran."
        } else {
            "Aktifkan pengingat harian agar tidak lupa mencatat pengeluaran sebelum tidur (default 20:00)."
        }

        val builder = MaterialAlertDialogBuilder(ctx)
            .setTitle("Pengingat Harian")
            .setMessage(message)
            .setNegativeButton(R.string.batal, null)

        if (enabled) {
            builder
                .setPositiveButton("Ubah Jam") { _, _ ->
                    showReminderTimePicker(hour, minute)
                }
                .setNeutralButton("Matikan") { _, _ ->
                    ReminderScheduler.disableDailyReminder(ctx)
                    updateReminderIconState()
                    UiMotion.popIcon(binding.btnHeaderReminderGroup)
                    Toast.makeText(ctx, "Pengingat harian dimatikan", Toast.LENGTH_SHORT).show()
                }
        } else {
            builder
                .setPositiveButton("Aktifkan ($formatted)") { _, _ ->
                    enableReminderWithPermissionCheck(hour, minute)
                }
                .setNeutralButton("Pilih Jam") { _, _ ->
                    showReminderTimePicker(hour, minute)
                }
        }
        builder.show()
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
        val options = arrayOf("Bagikan Ringkasan (Teks)", "Export File CSV (Excel / Sheets)")
        MaterialAlertDialogBuilder(ctx)
            .setTitle("Bagikan Laporan Siklus")
            .setItems(options) { _, which ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val budget = viewModel.latestBudget.value
                    val cycleTx = withContext(Dispatchers.IO) {
                        viewModel.getCycleTransactionsSync(budget)
                    }
                    if (!isAdded) return@launch
                    if (which == 0) {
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
                    } else {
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
            }
            .setNegativeButton(R.string.batal, null)
            .show()
    }

    private fun restorePendingDashboardDialog() {
        if (!isAdded || _binding == null || activeDialog?.isShowing == true) return
        if (uiDraftViewModel.pendingOpenSetupBudget) {
            uiDraftViewModel.pendingOpenSetupBudget = false
            switchDashboardTab(DashboardTab.TRANSAKSI, animateTransition = false)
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
        val sheet = BottomSheetDialog(ctx)
        sheet.setContentView(sheetBinding.root)
        configureBottomSheet(sheet)

        val existingPhotoPath = AppPreferences.getProfilePhotoPath(ctx)
        val draft = restoringDraft ?: UiDraftViewModel.DashboardDialogDraft.Settings(
            profileNameText = AppPreferences.getProfileName(ctx),
            profileNoteText = AppPreferences.getProfileNote(ctx),
            profilePhotoPath = existingPhotoPath,
            originalProfilePhotoPath = existingPhotoPath
        )
        uiDraftViewModel.activeDashboardDialog = draft
        var saved = false

        fun updatePreview(nameText: String, noteText: String) {
            sheetBinding.tvSettingsProfilePreview.text = nameText.trim().ifBlank { "Anak Kos" }
            sheetBinding.tvSettingsNotePreview.text = noteText.trim().ifBlank {
                "Profil tampil di beranda Ringkasan"
            }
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
                sheetBinding.btnRemoveProfilePhoto.visibility = View.VISIBLE
            } else {
                sheetBinding.ivSettingsAvatarPhoto.dispose()
                sheetBinding.ivSettingsAvatarPhoto.visibility = View.GONE
                sheetBinding.ivSettingsAvatarPlaceholder.visibility = View.VISIBLE
                sheetBinding.btnRemoveProfilePhoto.visibility = View.GONE
            }
        }

        sheetBinding.etProfileName.setText(draft.profileNameText)
        sheetBinding.etProfileName.setSelection(draft.profileNameText.length)
        sheetBinding.etProfileNote.setText(draft.profileNoteText)
        sheetBinding.etProfileNote.setSelection(draft.profileNoteText.length)
        updatePreview(draft.profileNameText, draft.profileNoteText)
        renderSettingsAvatar(draft.profilePhotoPath)

        val accountEmail = AppPreferences.getCurrentUserEmail(ctx)
        val accountProvider = AppPreferences.getCurrentUserProvider(ctx)
        val accountPersona = AppPreferences.getCurrentUserType(ctx)
        if (accountEmail.isNotBlank()) {
            sheetBinding.tvSettingsAccountEmail.text = accountEmail
            sheetBinding.tvSettingsAccountEmail.visibility = View.VISIBLE
        } else {
            sheetBinding.tvSettingsAccountEmail.visibility = View.GONE
        }
        val providerLabel = if (accountProvider == "GOOGLE") "Akun Google" else "Akun Email"
        sheetBinding.tvSettingsAccountBadge.text =
            "$providerLabel • ${UserPersonaType.label(accountPersona)}"

        onPhotoSelectedCallback = { savedPath ->
            val prevPath = draft.profilePhotoPath
            if (!prevPath.isNullOrBlank() && prevPath != draft.originalProfilePhotoPath && prevPath != savedPath) {
                ImageStorageHelper.deleteImageIfExists(prevPath)
            }
            draft.profilePhotoPath = savedPath
            renderSettingsAvatar(savedPath)
        }

        sheetBinding.cardSettingsAvatar.setOnClickListener { launchGalleryPicker() }
        sheetBinding.btnPickProfileGallery.setOnClickListener { launchGalleryPicker() }
        sheetBinding.btnPickProfileCamera.setOnClickListener { launchCameraCapture() }
        sheetBinding.btnRemoveProfilePhoto.setOnClickListener {
            val prevPath = draft.profilePhotoPath
            if (!prevPath.isNullOrBlank() && prevPath != draft.originalProfilePhotoPath) {
                ImageStorageHelper.deleteImageIfExists(prevPath)
            }
            draft.profilePhotoPath = null
            renderSettingsAvatar(null)
        }

        sheetBinding.etProfileName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                draft.profileNameText = s?.toString().orEmpty()
                updatePreview(draft.profileNameText, draft.profileNoteText)
            }
        })

        sheetBinding.etProfileNote.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                draft.profileNoteText = s?.toString().orEmpty()
                updatePreview(draft.profileNameText, draft.profileNoteText)
            }
        })

        val reminderEnabled = ReminderScheduler.isEnabled(ctx)
        sheetBinding.tvSettingsReminderStatus.text = if (reminderEnabled) {
            "Aktif pukul ${ReminderScheduler.formatTime(ReminderScheduler.getHour(ctx), ReminderScheduler.getMinute(ctx))}"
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

        sheetBinding.btnSaveProfile.setOnClickListener {
            saved = true
            val newName = sheetBinding.etProfileName.text?.toString().orEmpty()
            val newNote = sheetBinding.etProfileNote.text?.toString().orEmpty()
            AppPreferences.setProfileName(ctx, newName)
            AppPreferences.setProfileNote(ctx, newNote)
            val oldPhoto = draft.originalProfilePhotoPath
            val newPhoto = draft.profilePhotoPath
            AppPreferences.setProfilePhotoPath(ctx, newPhoto)
            viewModel.updateUserProfile(newName, newNote, newPhoto)
            if (!oldPhoto.isNullOrBlank() && oldPhoto != newPhoto) {
                ImageStorageHelper.deleteImageIfExists(oldPhoto)
            }
            renderProfileHeader()
            Toast.makeText(ctx, "Profil diperbarui", Toast.LENGTH_SHORT).show()
            sheet.dismiss()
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
            MaterialAlertDialogBuilder(ctx)
                .setTitle("Muat Data Simulasi Expo?")
                .setMessage(
                    "Aplikasi akan diisi dengan contoh data realistis anak kos selama 7 hari terakhir (uang saku Rp 1,5 juta, brankas terkunci, grafik tren 7 hari, komposisi kategori, dan 2 target barang).\n\nKamu bisa mengosongkannya kembali kapan saja lewat tombol Reset Data Saku."
                )
                .setNegativeButton(R.string.batal, null)
                .setPositiveButton("Muat Data Demo") { _, _ ->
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
                }
                .show()
        }

        sheetBinding.rowSettingsResetData.setOnClickListener {
            MaterialAlertDialogBuilder(ctx)
                .setTitle("Reset Data Saku?")
                .setMessage(
                    "Semua pengaturan uang saku, riwayat transaksi, brankas, target tabungan, dan menu custom akan dikosongkan ke Rp 0 (kondisi awal pengguna baru).\n\nNama profil dan pilihan tema tetap tersimpan."
                )
                .setNegativeButton(R.string.batal, null)
                .setPositiveButton("Ya, Reset ke Awal") { _, _ ->
                    AppPreferences.setOnboardingDismissed(ctx, false)
                    uiDraftViewModel.txFilter = "all"
                    uiDraftViewModel.txPeriodFilter = "all"
                    uiDraftViewModel.txSearchQuery = ""
                    uiDraftViewModel.isTxSearchVisible = false
                    selectedTxFilter = "all"
                    selectedTxPeriod = "all"
                    txSearchQuery = ""
                    binding.etSearchTransactions.setText("")
                    binding.chipGroupTxPeriod.check(R.id.chipPeriodAll)
                    binding.chipGroupTxFilter.check(R.id.chipFilterAll)
                    binding.layoutHistorySearchBox.visibility = View.GONE

                    viewModel.resetAllFinancialData {
                        if (isAdded && _binding != null) {
                            switchDashboardTab(DashboardTab.TRANSAKSI, animateTransition = true)
                            renderOnboardingGuide()
                            Toast.makeText(
                                requireContext(),
                                "Data berhasil direset ke awal (Rp 0)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    sheet.dismiss()
                }
                .show()
        }

        sheetBinding.rowSettingsLogout.setOnClickListener {
            val emailInfo = AppPreferences.getCurrentUserEmail(ctx)
                .takeIf { it.isNotBlank() }
                ?.let { " ($it)" }
                .orEmpty()
            MaterialAlertDialogBuilder(ctx)
                .setTitle("Keluar dari Akun?")
                .setMessage(
                    "Keluar dari akun saat ini$emailInfo?\n\nSeluruh data uang saku, transaksi, brankas, dan target akun ini tetap tersimpan aman dan akan kembali saat kamu masuk lagi."
                )
                .setNegativeButton(R.string.batal, null)
                .setPositiveButton("Keluar Akun") { _, _ ->
                    sheet.dismiss()
                    val appCtx = requireContext().applicationContext
                    viewLifecycleOwner.lifecycleScope.launch {
                        runCatching {
                            CredentialManager.create(appCtx)
                                .clearCredentialState(ClearCredentialStateRequest())
                        }
                        AppPreferences.clearCurrentUserSession(appCtx)
                        if (!isAdded) return@launch
                        val intent = Intent(requireContext(), AuthActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        }
                        startActivity(intent)
                        requireActivity().finish()
                    }
                }
                .show()
        }

        sheetBinding.btnCloseSettings.setOnClickListener { sheet.dismiss() }

        captureActiveDialogDraft = {
            draft.profileNameText = sheetBinding.etProfileName.text?.toString().orEmpty()
            draft.profileNoteText = sheetBinding.etProfileNote.text?.toString().orEmpty()
        }
        activeDialog = sheet

        sheet.setOnDismissListener {
            onPhotoSelectedCallback = null
            if (!saved &&
                !isDismissingForConfigChange &&
                !draft.profilePhotoPath.isNullOrBlank() &&
                draft.profilePhotoPath != draft.originalProfilePhotoPath
            ) {
                ImageStorageHelper.deleteImageIfExists(draft.profilePhotoPath)
            }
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
        val sheet = BottomSheetDialog(requireContext())
        sheet.setContentView(sheetBinding.root)
        configureBottomSheet(sheet)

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

        fun updateTypeUI() {
            sheetBinding.chipGroupCategory.visibility = if (isExpense) View.VISIBLE else View.GONE
            sheetBinding.chipGroupIncomeCategory.visibility = if (isExpense) View.GONE else View.VISIBLE
            if (editing == null) {
                sheetBinding.tvExpenseSheetTitle.text =
                    if (isExpense) "Catat pengeluaran" else "Tambah pemasukan"
                sheetBinding.tvExpenseSheetSub.text = if (isExpense) {
                    "Memotong jatah hari ini — sisa uang tetap aman"
                } else {
                    "Menambah sisa uang & jatah harian tanpa ubah total awal"
                }
                sheetBinding.btnSaveExpense.text =
                    if (isExpense) getString(R.string.simpan) else "Tambah Pemasukan"
            }
            sheetBinding.tilExpenseAmount.hint = if (isExpense) {
                getString(R.string.hint_jumlah)
            } else {
                "Nominal pemasukan"
            }
            sheetBinding.tilDescription.hint = if (isExpense) {
                getString(R.string.hint_deskripsi)
            } else {
                "Sumber pemasukan (cth: Freelance, Kiriman)"
            }
            updateIncomeImpactPreview()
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
        updateTypeUI()

        CurrencyFormatter.attachThousandSeparator(sheetBinding.etAmount) {
            sheetBinding.tilExpenseAmount.error = null
            draft.amountText = sheetBinding.etAmount.text?.toString().orEmpty()
            updateIncomeImpactPreview()
        }
        sheetBinding.etDescription.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                draft.descriptionText = s?.toString().orEmpty()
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
            val options = arrayOf("Ambil dari Kamera", "Pilih dari Galeri")
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Ganti Foto Detail")
                .setItems(options) { _, which ->
                    if (which == 0) launchCameraCapture() else launchGalleryPicker()
                }
                .show()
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
                sheetBinding.tilExpenseAmount.error = if (isExpense) {
                    "Masukkan nominal pengeluaran"
                } else {
                    "Masukkan nominal pemasukan"
                }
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
        val sheet = BottomSheetDialog(requireContext())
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
        val sheetBinding = DialogSetupBudgetBinding.inflate(layoutInflater)
        val sheet = BottomSheetDialog(requireContext())
        sheet.setContentView(sheetBinding.root)
        configureBottomSheet(sheet)

        val context = requireContext()
        val colorBorderSoft = ContextCompat.getColor(context, R.color.border_soft)
        val colorPrimary = ContextCompat.getColor(context, R.color.primary)
        val colorAccent = ContextCompat.getColor(context, R.color.accent)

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
            expandedCategoryName = if (existing == null) SheetCategory.SCHEDULE.name else null,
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
        var expandedCategory: SheetCategory? = draft.expandedCategoryName?.let { name ->
            SheetCategory.entries.firstOrNull { it.name == name }
        }

        fun setExpandedCategory(target: SheetCategory?, animate: Boolean = true) {
            expandedCategory = target
            draft.expandedCategoryName = target?.name
            if (animate) {
                TransitionManager.beginDelayedTransition(sheetBinding.layoutSheetContainer)
            }

            val isSchedule = target == SheetCategory.SCHEDULE
            val isBudget = target == SheetCategory.BUDGET
            val isCurrent = target == SheetCategory.CURRENT
            val isProtected = target == SheetCategory.PROTECTED

            fun rotateArrow(arrow: android.widget.TextView, expanded: Boolean) {
                arrow.text = "▸"
                val targetAngle = if (expanded) 90f else 0f
                if (animate && arrow.isLaidOut) {
                    arrow.animate()
                        .rotation(targetAngle)
                        .setDuration(200L)
                        .setInterpolator(UiMotion.sleekEaseOut)
                        .start()
                } else {
                    arrow.animate().cancel()
                    arrow.rotation = targetAngle
                }
            }

            sheetBinding.bodyCatSchedule.visibility = if (isSchedule) View.VISIBLE else View.GONE
            rotateArrow(sheetBinding.tvArrowSchedule, isSchedule)
            sheetBinding.cardCatSchedule.strokeColor = if (isSchedule) colorPrimary else colorBorderSoft

            sheetBinding.bodyCatBudget.visibility = if (isBudget) View.VISIBLE else View.GONE
            rotateArrow(sheetBinding.tvArrowBudget, isBudget)
            sheetBinding.cardCatBudget.strokeColor = if (isBudget) colorPrimary else colorBorderSoft

            sheetBinding.bodyCatCurrent.visibility = if (isCurrent) View.VISIBLE else View.GONE
            rotateArrow(sheetBinding.tvArrowCurrent, isCurrent)
            sheetBinding.cardCatCurrent.strokeColor = if (isCurrent) colorAccent else colorBorderSoft

            sheetBinding.bodyCatProtected.visibility = if (isProtected) View.VISIBLE else View.GONE
            rotateArrow(sheetBinding.tvArrowProtected, isProtected)
            sheetBinding.cardCatProtected.strokeColor = if (isProtected) colorPrimary else colorBorderSoft
        }

        fun toggleCategory(category: SheetCategory) {
            val next = if (expandedCategory == category) null else category
            setExpandedCategory(next, animate = true)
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
                CycleType.MINGGUAN -> "Mingguan • Setiap ${DateUtils.getDayOfWeekName(selectedWeekday)}"
                CycleType.DUA_MINGGUAN -> "2 Mingguan • ${DateUtils.formatDate(nextPayday)}"
                CycleType.CUSTOM -> "Tiap $interval Hari • ${DateUtils.formatDate(nextPayday)}"
                else -> {
                    val day = sheetBinding.etPayday.text?.toString()?.toIntOrNull()?.coerceIn(1, 31) ?: 1
                    "Bulanan • Tanggal $day ($daysLeft hari lagi)"
                }
            }
            sheetBinding.tvSummarySchedule.text = scheduleSummaryPrefix

            val periodicBudget = CurrencyFormatter.parsePlainNumber(sheetBinding.etBudget.text?.toString()) ?: 0.0
            val rawCurrent = CurrencyFormatter.parsePlainNumber(sheetBinding.etCurrentBalance.text?.toString())
            val effectiveCurrent = rawCurrent ?: periodicBudget
            val brankas = CurrencyFormatter.parsePlainNumber(sheetBinding.etBrankas.text?.toString()) ?: 0.0
            val fixedCost = CurrencyFormatter.parsePlainNumber(sheetBinding.etFixedCost.text?.toString()) ?: 0.0
            val protectedTotal = brankas + fixedCost

            val cycleWord = when (selectedCycleType) {
                CycleType.MINGGUAN -> "minggu"
                CycleType.DUA_MINGGUAN -> "2 minggu"
                CycleType.CUSTOM -> "$interval hari"
                else -> "bulan"
            }
            sheetBinding.tvSummaryBudget.text = if (periodicBudget > 0.0) {
                "${CurrencyFormatter.format(periodicBudget)} / $cycleWord"
            } else {
                "Ketuk untuk mengisi nominal"
            }

            sheetBinding.tvSummaryCurrent.text = when {
                rawCurrent != null -> "${CurrencyFormatter.format(rawCurrent)} saat ini"
                periodicBudget > 0.0 -> "Utuh (${CurrencyFormatter.format(periodicBudget)})"
                else -> "Mengikuti nominal kiriman"
            }

            sheetBinding.tvProtectedSummary.text = if (protectedTotal > 0.0) {
                "Diamankan ${CurrencyFormatter.format(protectedTotal)}"
            } else {
                "Opsional • Belum ada dana dikunci"
            }

            if (periodicBudget <= 0.0 && (rawCurrent == null || rawCurrent <= 0.0)) {
                sheetBinding.layoutLivePreview.setBackgroundResource(R.drawable.bg_status_card)
                sheetBinding.tvPreviewBadge.text = "Siap Diatur"
                sheetBinding.tvPreviewDaily.text = "Rp 0 / hari"
                sheetBinding.tvPreviewDetail.text =
                    "Pilih kategori di atas untuk mengatur uang saku"
                return
            }

            if (protectedTotal > effectiveCurrent) {
                sheetBinding.layoutLivePreview.setBackgroundResource(R.drawable.bg_status_darurat)
                sheetBinding.tvPreviewBadge.text = "Melebihi Saldo"
                sheetBinding.tvPreviewDaily.text = "Periksa Dana Kunci"
                sheetBinding.tvPreviewDetail.text =
                    "Brankas + biaya tetap (${CurrencyFormatter.format(protectedTotal)}) melebihi uang sekarang (${CurrencyFormatter.format(effectiveCurrent)})"
                return
            }

            val usableNow = (effectiveCurrent - protectedTotal).coerceAtLeast(0.0)
            val dailyAllowance = usableNow / daysLeft
            val previewStatus = BudgetCalculator.determineStatus(
                remainingAllowance = dailyAllowance,
                sisaUang = usableNow
            )

            val bgRes = when (previewStatus) {
                FinancialStatus.SULTAN -> R.drawable.bg_status_card
                FinancialStatus.WASPADA -> R.drawable.bg_status_waspada
                FinancialStatus.DARURAT -> R.drawable.bg_status_darurat
            }
            sheetBinding.layoutLivePreview.setBackgroundResource(bgRes)
            sheetBinding.tvPreviewBadge.text = previewStatus.label
            sheetBinding.tvPreviewDaily.text = "${CurrencyFormatter.format(dailyAllowance)} / hari"
            val remainingPool = (usableNow - dailyAllowance).coerceAtLeast(0.0)
            sheetBinding.tvPreviewDetail.text = if (daysLeft > 1) {
                "Jatah hari ini ${CurrencyFormatter.format(dailyAllowance)} • Sisa uang saku ${CurrencyFormatter.format(remainingPool)} (${daysLeft - 1} hari berikutnya)"
            } else {
                "Uang siap pakai ${CurrencyFormatter.format(usableNow)} dialokasikan untuk hari ini"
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
            sheetBinding.tilCustomInterval.visibility =
                if (selectedCycleType == CycleType.CUSTOM) View.VISIBLE else View.GONE

            when (selectedCycleType) {
                CycleType.BULANAN -> {
                    sheetBinding.tvPeriodicBudgetLabel.text = "2. Uang Kiriman Bulanan"
                    sheetBinding.tvPeriodicBudgetSub.text = "Nominal rutin yang diterima setiap bulan"
                    sheetBinding.tilBudget.hint = "Nominal kiriman bulanan"
                }
                CycleType.DUA_MINGGUAN -> {
                    sheetBinding.tvPeriodicBudgetLabel.text = "2. Uang Kiriman 2 Mingguan"
                    sheetBinding.tvPeriodicBudgetSub.text = "Nominal rutin yang diterima tiap 2 minggu"
                    sheetBinding.tilBudget.hint = "Nominal kiriman 2 mingguan"
                }
                CycleType.MINGGUAN -> {
                    sheetBinding.tvPeriodicBudgetLabel.text = "2. Uang Kiriman Mingguan"
                    sheetBinding.tvPeriodicBudgetSub.text = "Nominal rutin yang diterima setiap minggu"
                    sheetBinding.tilBudget.hint = "Nominal kiriman mingguan"
                }
                else -> {
                    sheetBinding.tvPeriodicBudgetLabel.text = "2. Jumlah Uang Kiriman"
                    sheetBinding.tvPeriodicBudgetSub.text = "Nominal rutin yang diterima setiap siklus"
                    sheetBinding.tilBudget.hint = "Nominal kiriman per siklus"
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
            sheetBinding.tilBudget.error = null
            draft.budgetText = sheetBinding.etBudget.text?.toString().orEmpty()
            updateLiveSimulation()
        }
        CurrencyFormatter.attachThousandSeparator(sheetBinding.etCurrentBalance) {
            sheetBinding.tilCurrentBalance.error = null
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
                sheetBinding.tilPaydayDay.error = null
                draft.paydayText = s?.toString().orEmpty()
                updateLiveSimulation()
            }
        })

        sheetBinding.etCustomInterval.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                sheetBinding.tilCustomInterval.error = null
                draft.customIntervalText = s?.toString().orEmpty()
                updateLiveSimulation()
            }
        })

        setExpandedCategory(expandedCategory, animate = false)
        updateCycleScheduleUI()

        sheetBinding.headerCatSchedule.setOnClickListener { toggleCategory(SheetCategory.SCHEDULE) }
        sheetBinding.headerCatBudget.setOnClickListener { toggleCategory(SheetCategory.BUDGET) }
        sheetBinding.headerCatCurrent.setOnClickListener { toggleCategory(SheetCategory.CURRENT) }
        sheetBinding.headerCatProtected.setOnClickListener { toggleCategory(SheetCategory.PROTECTED) }

        sheetBinding.btnNextFromSchedule.setOnClickListener {
            setExpandedCategory(SheetCategory.BUDGET, animate = true)
            sheetBinding.etBudget.post { sheetBinding.etBudget.requestFocus() }
        }
        sheetBinding.btnNextFromBudget.setOnClickListener {
            setExpandedCategory(SheetCategory.CURRENT, animate = true)
        }
        sheetBinding.btnNextFromCurrent.setOnClickListener {
            setExpandedCategory(SheetCategory.PROTECTED, animate = true)
        }
        UiMotion.attachPressBounce(
            sheetBinding.btnNextFromSchedule,
            sheetBinding.btnNextFromBudget,
            sheetBinding.btnNextFromCurrent,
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
                setExpandedCategory(SheetCategory.BUDGET)
                Toast.makeText(context, "Isi nominal kiriman terlebih dahulu", Toast.LENGTH_SHORT).show()
            }
        }

        sheetBinding.btnCloseSheet.setOnClickListener { sheet.dismiss() }
        sheetBinding.btnCancelBudget.setOnClickListener { sheet.dismiss() }

        sheetBinding.btnSaveBudget.setOnClickListener {
            sheetBinding.tilBudget.error = null
            sheetBinding.tilCurrentBalance.error = null
            sheetBinding.tilPaydayDay.error = null
            sheetBinding.tilCustomInterval.error = null

            val periodicBudget = CurrencyFormatter.parsePlainNumber(sheetBinding.etBudget.text?.toString()) ?: 0.0
            if (periodicBudget <= 0.0) {
                setExpandedCategory(SheetCategory.BUDGET)
                sheetBinding.tilBudget.error = "Masukkan jumlah uang tiap kiriman"
                sheetBinding.etBudget.requestFocus()
                return@setOnClickListener
            }

            var savedPaydayDay = 1
            var savedIntervalDays = 30
            when (selectedCycleType) {
                CycleType.BULANAN -> {
                    val day = sheetBinding.etPayday.text?.toString()?.toIntOrNull() ?: 0
                    if (day !in 1..31) {
                        setExpandedCategory(SheetCategory.SCHEDULE)
                        sheetBinding.tilPaydayDay.error = "Masukkan tanggal antara 1 sampai 31"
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
                        setExpandedCategory(SheetCategory.SCHEDULE)
                        sheetBinding.tilCustomInterval.error = "Masukkan siklus antara 1 - 365 hari"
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
                setExpandedCategory(SheetCategory.CURRENT)
                sheetBinding.tilCurrentBalance.error = "Masukkan nominal yang valid"
                return@setOnClickListener
            }

            if (brankas + fixedCost > currentBalance) {
                setExpandedCategory(SheetCategory.PROTECTED)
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
            draft.expandedCategoryName = expandedCategory?.name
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
