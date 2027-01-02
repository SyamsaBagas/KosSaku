package com.bumbuhabang.kossaku.ui.riwayat

import android.content.ActivityNotFoundException
import android.content.res.ColorStateList
import android.graphics.Paint
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import coil.dispose
import coil.load
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.local.CategoryTotal
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.databinding.DialogAddTransactionBinding
import com.bumbuhabang.kossaku.databinding.DialogTransactionDetailBinding
import com.bumbuhabang.kossaku.databinding.FragmentRiwayatBinding
import com.bumbuhabang.kossaku.databinding.ItemCategoryBreakdownBinding
import com.bumbuhabang.kossaku.ui.PageTransitionNavigator
import com.bumbuhabang.kossaku.ui.UiDraftViewModel
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.ui.brankas.BrankasEmergencyDialog
import com.bumbuhabang.kossaku.ui.dashboard.DailyExpenseBarChartView
import com.bumbuhabang.kossaku.ui.dashboard.DashboardViewModel
import com.bumbuhabang.kossaku.ui.dashboard.DonutChartView
import com.bumbuhabang.kossaku.ui.transaction.TransactionAdapter
import com.bumbuhabang.kossaku.util.BudgetCalculator
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.bumbuhabang.kossaku.util.DateUtils
import com.bumbuhabang.kossaku.util.ImageStorageHelper
import com.bumbuhabang.kossaku.util.ReportExporter
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.MaterialDatePicker
import com.bumbuhabang.kossaku.ui.KosSakuDialog
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RiwayatFragment : Fragment() {

    private var _binding: FragmentRiwayatBinding? = null
    private val binding get() = _binding!!
    private val viewModel: DashboardViewModel by activityViewModels()
    private val uiDraftViewModel: UiDraftViewModel by activityViewModels()
    private lateinit var transactionAdapter: TransactionAdapter

    private var pendingCameraFile: File? = null
    private var pendingDetailTxId: Long? = null
    private var onPhotoSelectedCallback: ((String) -> Unit)? = null

    private var allTransactionsCache: List<Transaction> = emptyList()
    private var selectedTxFilter: String = "all"
    private var selectedTxPeriod: String = "all"
    private var txSearchQuery: String = ""
    private var showAllTransactions: Boolean = true
    private var currentTab: RiwayatTab = RiwayatTab.RIWAYAT
    private var activeDialog: android.app.Dialog? = null
    private var captureActiveDialogDraft: (() -> Unit)? = null
    private var isDismissingForConfigChange: Boolean = false

    private enum class RiwayatTab {
        INSIGHT, RIWAYAT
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
        _binding = FragmentRiwayatBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        currentTab = RiwayatTab.entries.getOrElse(uiDraftViewModel.riwayatTabIndex) {
            RiwayatTab.RIWAYAT
        }
        selectedTxFilter = uiDraftViewModel.txFilter
        selectedTxPeriod = uiDraftViewModel.txPeriodFilter
        txSearchQuery = uiDraftViewModel.txSearchQuery
        showAllTransactions = uiDraftViewModel.showAllTransactions
        binding.layoutHistorySearchBox.visibility =
            if (uiDraftViewModel.isTxSearchVisible) View.VISIBLE else View.GONE

        binding.segmentedRiwayatTabs.setSegments(listOf("Insight", "Riwayat"))
        setupRecyclerView()
        setupTransactionFilters()
        setupScrollAwareFab()
        setupInteractiveAnimations()
        binding.fabAddExpense.isExtended = true
        switchRiwayatTab(currentTab, animateTransition = false)
        observeData()
        setupClickListeners()
        view.post { restorePendingDialog() }
    }

    private fun setupScrollAwareFab() {
        binding.scrollRiwayat.setOnScrollChangeListener(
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
            binding.btnEmptyInsightAction,
            binding.btnEmptyHistoryAction,
            binding.btnFilterHistory,
            binding.btnQuickResetHistoryFilters,
            binding.fabAddExpense
        )
    }

    private fun switchRiwayatTab(tab: RiwayatTab, animateTransition: Boolean = true) {
        val previousIndex = currentTab.ordinal
        currentTab = tab
        uiDraftViewModel.riwayatTabIndex = tab.ordinal

        val subViews = listOf(
            binding.layoutModeInsight,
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

        binding.segmentedRiwayatTabs.setSelectedIndex(
            tab.ordinal,
            animate = binding.segmentedRiwayatTabs.isLaidOut
        )

        if (tab == RiwayatTab.INSIGHT) {
            binding.barChartDailyExpense.post {
                if (_binding != null) binding.barChartDailyExpense.playEntranceAnimation()
            }
            binding.donutCategoryChart.post {
                if (_binding != null) binding.donutCategoryChart.playEntranceAnimation()
            }
        }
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

    private fun setupTransactionFilters() {
        binding.etSearchTransactions.setText(txSearchQuery)
        binding.etSearchTransactions.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                txSearchQuery = s?.toString()?.trim().orEmpty()
                uiDraftViewModel.txSearchQuery = txSearchQuery
                renderFilteredTransactions()
            }
        })

        binding.btnFilterHistory.setOnClickListener {
            showHistoryFilterBottomSheet()
        }

        binding.btnQuickResetHistoryFilters.setOnClickListener {
            resetHistoryFilters()
        }

        updateHistoryFilterSummaryUI(animate = false)
    }

    private fun resetHistoryFilters() {
        selectedTxPeriod = "all"
        selectedTxFilter = "all"
        uiDraftViewModel.txPeriodFilter = selectedTxPeriod
        uiDraftViewModel.txFilter = selectedTxFilter
        binding.etSearchTransactions.setText("")
        updateHistoryFilterSummaryUI(animate = true)
        renderFilteredTransactions(triggerLayoutAnim = true)
    }

    private fun showHistoryFilterBottomSheet() {
        val sheet = BottomSheetDialog(requireContext(), R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        val view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_filter_riwayat, null)
        sheet.setContentView(view)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val chipGroupPeriod = view.findViewById<com.google.android.material.chip.ChipGroup>(R.id.chipGroupTxPeriodSheet)
        val chipGroupCat = view.findViewById<com.google.android.material.chip.ChipGroup>(R.id.chipGroupTxFilterSheet)
        val btnClose = view.findViewById<android.widget.ImageButton>(R.id.btnCloseHistoryFilter)
        val btnReset = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnResetHistoryFilterSheet)
        val btnApply = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnApplyHistoryFilterSheet)

        UiMotion.attachPressBounce(btnReset, btnApply, pressedScale = 0.95f)

        chipGroupPeriod.check(
            when (selectedTxPeriod) {
                "today" -> R.id.chipPeriodToday
                "week" -> R.id.chipPeriodWeek
                "cycle" -> R.id.chipPeriodCycle
                else -> R.id.chipPeriodAll
            }
        )
        chipGroupCat.check(
            when (selectedTxFilter) {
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
        )

        btnClose.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, view) }
        btnReset.setOnClickListener {
            UiMotion.dismissDialogWithExit(sheet, view) {
                resetHistoryFilters()
            }
        }
        btnApply.setOnClickListener {
            selectedTxPeriod = when (chipGroupPeriod.checkedChipId) {
                R.id.chipPeriodToday -> "today"
                R.id.chipPeriodWeek -> "week"
                R.id.chipPeriodCycle -> "cycle"
                else -> "all"
            }
            selectedTxFilter = when (chipGroupCat.checkedChipId) {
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
            uiDraftViewModel.txPeriodFilter = selectedTxPeriod
            uiDraftViewModel.txFilter = selectedTxFilter
            updateHistoryFilterSummaryUI(animate = true)
            renderFilteredTransactions(triggerLayoutAnim = true)
            UiMotion.dismissDialogWithExit(sheet, view)
        }

        activeDialog = sheet
        sheet.setOnDismissListener {
            if (activeDialog === sheet) activeDialog = null
        }
        sheet.show()
    }

    private fun updateHistoryFilterSummaryUI(animate: Boolean) {
        if (animate) {
            UiMotion.beginMorphTransition(binding.layoutTransactionControls, durationMs = 200L)
        }
        val ctx = requireContext()
        val activeParts = mutableListOf<String>()
        if (selectedTxPeriod != "all") {
            val pLabel = when (selectedTxPeriod) {
                "today" -> "Hari Ini"
                "week" -> "Minggu Ini"
                "cycle" -> "Siklus Ini"
                else -> ""
            }
            if (pLabel.isNotBlank()) activeParts.add(pLabel)
        }
        if (selectedTxFilter != "all") {
            val cLabel = when (selectedTxFilter) {
                "income" -> "Pemasukan"
                else -> TransactionAdapter.getCategoryLabel(selectedTxFilter)
            }
            activeParts.add(cLabel)
        }

        val count = activeParts.size
        binding.tvHistoryFilterLabel.text = if (count > 0) "Filter ($count)" else "Filter"
        val tintColor = ContextCompat.getColor(
            ctx,
            if (count > 0) R.color.ks_menu_tag_green else R.color.on_surface
        )
        binding.tvHistoryFilterLabel.setTextColor(tintColor)
        binding.ivHistoryFilterIcon.setColorFilter(tintColor)
        binding.btnFilterHistory.setBackgroundResource(
            if (count > 0) R.drawable.bg_menu_filter_pill_active else R.drawable.bg_menu_filter_pill
        )

        if (count > 0) {
            binding.layoutActiveHistoryFilters.visibility = View.VISIBLE
            binding.tvActiveHistoryFilters.text = "Filter: ${activeParts.joinToString(" · ")}"
        } else {
            binding.layoutActiveHistoryFilters.visibility = View.GONE
        }
    }

    private fun setupClickListeners() {
        binding.segmentedRiwayatTabs.setOnSegmentSelectedListener { index ->
            RiwayatTab.entries.getOrNull(index)?.let { selectedTab ->
                if (selectedTab != currentTab) {
                    switchRiwayatTab(selectedTab, animateTransition = true)
                }
            }
        }

        binding.scrollRiwayat.setHorizontalSwipeHandler(
            canSwipe = { direction ->
                (currentTab.ordinal + direction) in RiwayatTab.entries.indices
            },
            onSwipe = { direction ->
                RiwayatTab.entries.getOrNull(currentTab.ordinal + direction)?.let { targetTab ->
                    switchRiwayatTab(targetTab, animateTransition = true)
                }
            }
        )

        binding.fabAddExpense.setOnClickListener { showAddTransactionDialog(null) }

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

        binding.btnEmptyInsightAction.setOnClickListener {
            if (viewModel.latestBudget.value == null) {
                uiDraftViewModel.pendingOpenSetupBudget = true
                PageTransitionNavigator.navigateToTab(findNavController(), R.id.nav_dashboard)
            } else {
                showAddTransactionDialog(editing = null, defaultIsExpense = true)
            }
        }

        binding.btnEmptyHistoryAction.setOnClickListener {
            if (allTransactionsCache.isEmpty()) {
                showAddTransactionDialog(null)
            } else {
                resetHistoryFilters()
            }
        }
    }

    private fun observeData() {
        viewModel.latestBudget.observe(viewLifecycleOwner) { budget ->
            if (budget != null) {
                viewModel.calculateFinancials(budget)
            }
            updateInsightEmptyVisibility()
        }

        viewModel.jatahHarian.observe(viewLifecycleOwner) {
            renderDailyTrendChart()
        }

        viewModel.categoryBreakdown.observe(viewLifecycleOwner) { breakdown ->
            renderCategoryBreakdown(breakdown)
        }

        viewModel.allTransactions.observe(viewLifecycleOwner) { transactions ->
            allTransactionsCache = transactions
            if (transactions.isEmpty() && binding.scrollRiwayat.scrollY <= 24) {
                if (binding.fabAddExpense.isLaidOut) binding.fabAddExpense.extend()
                else binding.fabAddExpense.isExtended = true
            }
            renderFilteredTransactions()
            renderDailyTrendChart()
            viewModel.latestBudget.value?.let { viewModel.calculateFinancials(it) }
            restorePendingDialog()
        }
    }

    private fun renderFilteredTransactions(triggerLayoutAnim: Boolean = false) {
        val hasAny = allTransactionsCache.isNotEmpty()
        binding.layoutTransactionControls.visibility = if (hasAny) View.VISIBLE else View.GONE
        binding.btnFilterHistory.visibility = if (hasAny) View.VISIBLE else View.GONE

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

        transactionAdapter.submitTransactions(filtered)
        if (triggerLayoutAnim && filtered.isNotEmpty()) {
            UiMotion.runLayoutAnimation(binding.rvRecentTransactions, R.anim.layout_anim_menu_stagger)
        }
        val isEmpty = filtered.isEmpty()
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

    private fun configureBottomSheet(sheet: BottomSheetDialog) {
        sheet.behavior.peekHeight = resources.displayMetrics.heightPixels
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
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

    private fun restorePendingDialog() {
        if (!isAdded || _binding == null || activeDialog?.isShowing == true) return
        when (val draft = uiDraftViewModel.activeDashboardDialog) {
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
            else -> Unit
        }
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
                    if (!sheetBinding.chipDateToday.isChecked) sheetBinding.chipDateToday.isChecked = true
                }
                yesterdayStart -> {
                    sheetBinding.chipDateCustom.text = "Pilih tanggal"
                    if (!sheetBinding.chipDateYesterday.isChecked) sheetBinding.chipDateYesterday.isChecked = true
                }
                else -> {
                    sheetBinding.chipDateCustom.text = DateUtils.formatDate(selectedDateStart)
                    if (!sheetBinding.chipDateCustom.isChecked) sheetBinding.chipDateCustom.isChecked = true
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
                if (!picked) syncDateChipsUI()
            }
            picker.show(parentFragmentManager, "tx_date_picker_riwayat")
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
                val deltaSuffix = if (deltaDaily >= 1.0) " (+${CurrencyFormatter.format(deltaDaily)}/hr)" else ""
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

        if (isExpense) sheetBinding.chipTypeExpense.isChecked = true
        else sheetBinding.chipTypeIncome.isChecked = true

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

    override fun onDestroyView() {
        super.onDestroyView()
        if (activeDialog?.isShowing == true) {
            captureActiveDialogDraft?.invoke()
            isDismissingForConfigChange = true
            activeDialog?.dismiss()
            isDismissingForConfigChange = false
        }
        activeDialog = null
        captureActiveDialogDraft = null
        onPhotoSelectedCallback = null
        _binding = null
    }

    companion object {
        private const val KEY_PENDING_CAMERA_PATH = "riwayat_pending_camera_path"
        private const val KEY_PENDING_DETAIL_TX_ID = "riwayat_pending_detail_tx_id"
    }
}
