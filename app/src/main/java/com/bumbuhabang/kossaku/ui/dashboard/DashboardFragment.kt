package com.bumbuhabang.kossaku.ui.dashboard

import android.Manifest
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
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
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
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
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.databinding.DialogAddTransactionBinding
import com.bumbuhabang.kossaku.databinding.DialogSetupBudgetBinding
import com.bumbuhabang.kossaku.databinding.DialogTransactionDetailBinding
import com.bumbuhabang.kossaku.databinding.FragmentDashboardBinding
import com.bumbuhabang.kossaku.databinding.ItemCategoryBreakdownBinding
import com.bumbuhabang.kossaku.ui.transaction.TransactionAdapter
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.bumbuhabang.kossaku.util.DateUtils
import com.bumbuhabang.kossaku.util.ImageStorageHelper
import com.bumbuhabang.kossaku.util.ReminderScheduler
import com.bumbuhabang.kossaku.util.ReportExporter
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.datepicker.CalendarConstraints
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
    private lateinit var transactionAdapter: TransactionAdapter

    private var pendingCameraFile: File? = null
    private var pendingDetailTxId: Long? = null
    private var onPhotoSelectedCallback: ((String) -> Unit)? = null
    private var pendingReminderSchedule: Pair<Int, Int>? = null

    private var allTransactionsCache: List<Transaction> = emptyList()
    private var selectedTxFilter: String = "all"
    private var txSearchQuery: String = ""
    private var showAllTransactions: Boolean = true
    private var currentDashboardTab: DashboardTab = DashboardTab.TRANSAKSI
    private var isBalanceMasked: Boolean = false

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

        setupRecyclerView()
        setupTransactionFilters()
        setupWalletScrollDots()
        updateReminderIconState()
        updateBalanceVisibilityIcon()
        switchDashboardTab(currentDashboardTab)
        observeData()
        setupClickListeners()
    }

    private fun switchDashboardTab(tab: DashboardTab) {
        currentDashboardTab = tab
        backFromSubViewCallback.isEnabled = tab != DashboardTab.TRANSAKSI

        binding.scrollWondrHome.visibility = View.VISIBLE
        binding.layoutModeTransaksi.visibility =
            if (tab == DashboardTab.TRANSAKSI) View.VISIBLE else View.GONE
        binding.layoutModeInsight.visibility =
            if (tab == DashboardTab.INSIGHT) View.VISIBLE else View.GONE
        binding.layoutWondrHistory.visibility =
            if (tab == DashboardTab.RIWAYAT) View.VISIBLE else View.GONE

        binding.tabSegInsight.setBackgroundResource(
            if (tab == DashboardTab.INSIGHT) R.drawable.bg_wondr_segment_active else android.R.color.transparent
        )
        binding.tabSegInsight.setTypeface(
            null,
            if (tab == DashboardTab.INSIGHT) Typeface.BOLD else Typeface.NORMAL
        )

        binding.tabSegTransaksi.setBackgroundResource(
            if (tab == DashboardTab.TRANSAKSI) R.drawable.bg_wondr_segment_active else android.R.color.transparent
        )
        binding.tabSegTransaksi.setTypeface(
            null,
            if (tab == DashboardTab.TRANSAKSI) Typeface.BOLD else Typeface.NORMAL
        )

        binding.tabSegRiwayat.setBackgroundResource(
            if (tab == DashboardTab.RIWAYAT) R.drawable.bg_wondr_segment_active else android.R.color.transparent
        )
        binding.tabSegRiwayat.setTypeface(
            null,
            if (tab == DashboardTab.RIWAYAT) Typeface.BOLD else Typeface.NORMAL
        )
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
        renderSisaUangText()
    }

    private fun updateBalanceVisibilityIcon() {
        binding.btnToggleBalanceVisibility.setImageResource(
            if (isBalanceMasked) R.drawable.ic_eye_off else R.drawable.ic_eye_open
        )
    }

    private fun renderSisaUangText() {
        if (isBalanceMasked) {
            binding.tvSisaUang.text = "Rp********"
        } else if (viewModel.latestBudget.value != null) {
            binding.tvSisaUang.text = CurrencyFormatter.format(viewModel.sisaUang.value ?: 0.0)
        } else {
            binding.tvSisaUang.text = "Rp 0"
        }
    }

    private fun setupTransactionFilters() {
        binding.etSearchTransactions.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                txSearchQuery = s?.toString()?.trim().orEmpty()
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
            renderFilteredTransactions()
        }

        binding.tvQuickEditBudget.paintFlags =
            binding.tvQuickEditBudget.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        binding.tvQuickSetupGrid.paintFlags =
            binding.tvQuickSetupGrid.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        binding.tvGoAllHistoryLink.paintFlags =
            binding.tvGoAllHistoryLink.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        binding.tvToggleShowAll.paintFlags =
            binding.tvToggleShowAll.paintFlags or Paint.UNDERLINE_TEXT_FLAG

        binding.tvToggleShowAll.setOnClickListener {
            showAllTransactions = !showAllTransactions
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

        val filtered = allTransactionsCache.filter { tx ->
            val matchesCategory = when (selectedTxFilter) {
                "all" -> true
                "income" -> !tx.isExpense
                else -> tx.isExpense && tx.category == selectedTxFilter
            }
            val matchesQuery = txSearchQuery.isBlank() ||
                tx.description.contains(txSearchQuery, ignoreCase = true) ||
                TransactionAdapter.getCategoryLabel(tx.category).contains(txSearchQuery, ignoreCase = true)
            matchesCategory && matchesQuery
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
        binding.rvRecentTransactions.visibility = if (displayList.isEmpty()) View.GONE else View.VISIBLE
        binding.tvEmptyState.visibility = if (displayList.isEmpty()) View.VISIBLE else View.GONE
        binding.tvEmptyState.text = if (!hasAny) {
            getString(R.string.belum_ada_data)
        } else {
            "Tidak ada transaksi yang cocok dengan filter."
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
        binding.tvDonutTotalValue.text = CurrencyFormatter.format(total)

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
            rowBinding.progressBreakdown.progress = pct
            container.addView(rowBinding.root)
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
        viewModel.latestBudget.observe(viewLifecycleOwner) { budget ->
            if (budget != null) {
                binding.tvBrankasInfo.text = CurrencyFormatter.format(budget.brankasAmount)
                binding.tvSpentCycleLabel.text = CycleType.expensePeriodTitle(budget.cycleType)

                val cycleLabel = CycleType.label(budget.cycleType, budget.cycleIntervalDays)
                val nextDateStr = DateUtils.formatDate(budget.nextPayday)
                binding.tvCycleInfoBadge.text = "$cycleLabel • Kirim $nextDateStr ›"

                viewModel.calculateFinancials(budget)
            } else {
                binding.cardWarningBanner.visibility = View.GONE
                binding.layoutStatusCard.setBackgroundResource(R.drawable.bg_status_card)
                binding.tvStatusLabel.text = "BELUM DIATUR"
                binding.tvStatusLabel.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.on_surface)
                )
                binding.tvTopPillText.text = "Atur Saku"
                binding.tvCycleInfoBadge.text = "Ketuk untuk atur ›"
                binding.tvEstimasiBertahan.text = "Ketuk untuk atur uang saku"
                binding.tvStatusAdvice.text = getString(R.string.belum_atur_budget)
                renderSisaUangText()
                binding.tvJatahHarian.text = "Rp 0"
                binding.tvHariKiriman.text = "- hari"
                binding.tvRemainingToday.text = "Rp 0"
                binding.tvHeroSurplus.text = "Rp 0"
                binding.tvRemainingToday.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.primary_dark)
                )
                binding.tvTodayAllowanceCaption.text = "Belum diatur"
                binding.progressTodayAllowance.progress = 0
                binding.tvBrankasInfo.text = "Rp 0"
                binding.tvSpentCycleLabel.text = getString(R.string.total_pengeluaran)
            }
        }

        viewModel.sisaUang.observe(viewLifecycleOwner) {
            if (viewModel.latestBudget.value != null) {
                renderSisaUangText()
            }
        }

        viewModel.liveTotalMoney.observe(viewLifecycleOwner) { }

        viewModel.jatahHarian.observe(viewLifecycleOwner) {
            if (viewModel.latestBudget.value != null) {
                binding.tvJatahHarian.text = CurrencyFormatter.format(it)
            }
            renderDailyTrendChart()
        }

        viewModel.sisaHariKiriman.observe(viewLifecycleOwner) {
            if (viewModel.latestBudget.value != null) {
                binding.tvHariKiriman.text = "$it hari"
                binding.tvTopPillText.text = "$it hari lagi"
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
            binding.tvSpentToday.text = CurrencyFormatter.format(it)
            updateTodayAllowanceCard(viewModel.remainingToday.value ?: 0.0, it)
        }

        viewModel.remainingToday.observe(viewLifecycleOwner) { remaining ->
            updateTodayAllowanceCard(remaining, viewModel.spentToday.value ?: 0.0)
        }

        viewModel.spentMonth.observe(viewLifecycleOwner) {
            binding.tvSpentMonth.text = CurrencyFormatter.format(it)
        }

        viewModel.incomeCycle.observe(viewLifecycleOwner) { income ->
            if (income > 0.0) {
                binding.tvIncomeCycleInfo.visibility = View.VISIBLE
                binding.tvIncomeCycleInfo.text = "Masuk: +${CurrencyFormatter.format(income)}"
            } else {
                binding.tvIncomeCycleInfo.visibility = View.GONE
            }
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
            renderFilteredTransactions()
            renderDailyTrendChart()
            viewModel.latestBudget.value?.let { viewModel.calculateFinancials(it) }
        }
    }

    private fun updateTodayAllowanceCard(remaining: Double, spentToday: Double) {
        if (viewModel.latestBudget.value == null) {
            binding.tvRemainingToday.text = "Rp 0"
            binding.tvHeroSurplus.text = "Rp 0"
            binding.tvTodayAllowanceCaption.text = "Belum diatur"
            binding.progressTodayAllowance.progress = 0
            return
        }

        binding.tvRemainingToday.text = CurrencyFormatter.format(remaining)
        binding.tvHeroSurplus.text = CurrencyFormatter.format(remaining)
        val todayTotal = remaining + spentToday
        val percentRemaining = if (todayTotal > 0.0) {
            ((remaining / todayTotal) * 100).toInt().coerceIn(0, 100)
        } else {
            0
        }
        binding.progressTodayAllowance.progress = percentRemaining

        val ctx = requireContext()
        when {
            remaining <= 0.0 -> {
                binding.tvRemainingToday.setTextColor(ContextCompat.getColor(ctx, R.color.expense_red))
                binding.tvTodayAllowanceCaption.text = "Jatah hari ini habis"
            }
            percentRemaining <= 30 -> {
                binding.tvRemainingToday.setTextColor(ContextCompat.getColor(ctx, R.color.warning_text))
                binding.tvTodayAllowanceCaption.text = "Tersisa $percentRemaining% hari ini"
            }
            else -> {
                binding.tvRemainingToday.setTextColor(ContextCompat.getColor(ctx, R.color.on_surface))
                binding.tvTodayAllowanceCaption.text = "Tersisa $percentRemaining% hari ini"
            }
        }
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
    }

    private fun setupClickListeners() {
        binding.fabAddExpense.setOnClickListener { showAddTransactionDialog(null) }
        binding.cardStatusHero.setOnClickListener { showSetupBudgetDialog() }
        binding.cardDashedCycleInfo.setOnClickListener { showSetupBudgetDialog() }
        binding.pillTopAllowance.setOnClickListener { showSetupBudgetDialog() }
        binding.btnTopSetupBudget.setOnClickListener { showSetupBudgetDialog() }
        binding.tvQuickEditBudget.setOnClickListener { showSetupBudgetDialog() }
        binding.tvQuickSetupGrid.setOnClickListener { showSetupBudgetDialog() }
        binding.btnToggleBalanceVisibility.setOnClickListener { toggleBalanceMasked() }

        binding.cardPortfolioBrankas.setOnClickListener {
            findNavController().navigate(R.id.nav_brankas)
        }

        binding.tabSegInsight.setOnClickListener { switchDashboardTab(DashboardTab.INSIGHT) }
        binding.tabSegTransaksi.setOnClickListener { switchDashboardTab(DashboardTab.TRANSAKSI) }
        binding.tabSegRiwayat.setOnClickListener { switchDashboardTab(DashboardTab.RIWAYAT) }

        binding.btnToggleSearchHistory.setOnClickListener {
            val isShown = binding.layoutHistorySearchBox.visibility == View.VISIBLE
            binding.layoutHistorySearchBox.visibility = if (isShown) View.GONE else View.VISIBLE
            if (!isShown) {
                binding.etSearchTransactions.requestFocus()
            } else {
                binding.etSearchTransactions.setText("")
            }
        }
        binding.btnFilterExportHistory.setOnClickListener { showExportReportDialog() }

        // 4x2 Quick-Action Grid (Screenshot 1)
        binding.tileCatatExpense.setOnClickListener {
            showAddTransactionDialog(editing = null, defaultIsExpense = true)
        }
        binding.tileCatatIncome.setOnClickListener {
            showAddTransactionDialog(editing = null, defaultIsExpense = false)
        }
        binding.tileAturBudget.setOnClickListener { showSetupBudgetDialog() }
        binding.tileMenuHemat.setOnClickListener { findNavController().navigate(R.id.nav_menu) }
        binding.tileTarget.setOnClickListener { findNavController().navigate(R.id.nav_target) }
        binding.tileBrankas.setOnClickListener { findNavController().navigate(R.id.nav_brankas) }
        binding.tileReminder.setOnClickListener { showDailyReminderDialog() }
        binding.tileAllHistory.setOnClickListener {
            switchDashboardTab(DashboardTab.RIWAYAT)
            binding.scrollWondrHome.smoothScrollTo(0, 0)
        }
        binding.tvGoAllHistoryLink.setOnClickListener {
            switchDashboardTab(DashboardTab.RIWAYAT)
            binding.scrollWondrHome.smoothScrollTo(0, 0)
        }

        binding.btnGoMenuHemat.setOnClickListener {
            findNavController().navigate(R.id.nav_menu)
        }
        binding.btnDailyReminder.setOnClickListener { showDailyReminderDialog() }
        binding.btnHeaderReminderGroup.setOnClickListener { showDailyReminderDialog() }
        binding.btnExportReport.setOnClickListener { showExportReportDialog() }
        binding.btnHeaderExportGroup.setOnClickListener { showExportReportDialog() }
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

    private fun showAddTransactionDialog(
        editing: Transaction? = null,
        initialImagePath: String? = null,
        defaultIsExpense: Boolean = true
    ) {
        val sheetBinding = DialogAddTransactionBinding.inflate(layoutInflater)
        val sheet = BottomSheetDialog(requireContext())
        sheet.setContentView(sheetBinding.root)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        CurrencyFormatter.attachThousandSeparator(sheetBinding.etAmount) {
            sheetBinding.tilExpenseAmount.error = null
        }

        var isExpense = editing?.isExpense ?: defaultIsExpense
        if (editing == null && !defaultIsExpense) {
            sheetBinding.chipTypeIncome.isChecked = true
        }
        var selectedExpenseCategory = if (editing != null && editing.isExpense) editing.category else "makan"
        var selectedIncomeCategory = if (editing != null && !editing.isExpense) editing.category else "kiriman"
        val originalImagePath = editing?.imagePath
        var attachedImagePath: String? = initialImagePath ?: editing?.imagePath
        var isSaved = false

        fun updateTypeUI() {
            sheetBinding.chipGroupCategory.visibility = if (isExpense) View.VISIBLE else View.GONE
            sheetBinding.chipGroupIncomeCategory.visibility = if (isExpense) View.GONE else View.VISIBLE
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
        }

        if (editing != null) {
            sheetBinding.tvExpenseSheetTitle.text = "Edit transaksi"
            sheetBinding.tvExpenseSheetSub.text = "Perbarui nominal, kategori, atau foto bukti"
            sheetBinding.btnSaveExpense.text = "Simpan Perubahan"
            sheetBinding.etAmount.setText(CurrencyFormatter.formatPlainNumber(editing.amount))
            sheetBinding.etDescription.setText(editing.description)
            if (editing.isExpense) {
                sheetBinding.chipTypeExpense.isChecked = true
                when (editing.category) {
                    "makan" -> sheetBinding.chipMakan.isChecked = true
                    "transport" -> sheetBinding.chipTransport.isChecked = true
                    "jajan" -> sheetBinding.chipJajan.isChecked = true
                    "laundry" -> sheetBinding.chipLaundry.isChecked = true
                    "pulsa" -> sheetBinding.chipPulsa.isChecked = true
                    "tabungan" -> sheetBinding.chipTabungan.isChecked = true
                    else -> sheetBinding.chipLainnya.isChecked = true
                }
            } else {
                sheetBinding.chipTypeIncome.isChecked = true
                when (editing.category) {
                    "kiriman" -> sheetBinding.chipIncomeKiriman.isChecked = true
                    "freelance" -> sheetBinding.chipIncomeFreelance.isChecked = true
                    "bonus" -> sheetBinding.chipIncomeBonus.isChecked = true
                    else -> sheetBinding.chipIncomeLainnya.isChecked = true
                }
            }
        }
        updateTypeUI()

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
            updatePhotoPreviewUI()
        }

        sheetBinding.chipGroupTxType.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                isExpense = checkedIds[0] == R.id.chipTypeExpense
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
            }
        }

        sheetBinding.chipGroupIncomeCategory.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                selectedIncomeCategory = when (checkedIds[0]) {
                    R.id.chipIncomeKiriman -> "kiriman"
                    R.id.chipIncomeFreelance -> "freelance"
                    R.id.chipIncomeBonus -> "bonus"
                    else -> "pemasukan"
                }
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
            updatePhotoPreviewUI()
        }

        sheetBinding.btnCloseExpenseSheet.setOnClickListener { sheet.dismiss() }
        sheetBinding.btnCancelExpense.setOnClickListener { sheet.dismiss() }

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

            isSaved = true
            if (editing != null) {
                if (originalImagePath != null && originalImagePath != attachedImagePath) {
                    ImageStorageHelper.deleteImageIfExists(originalImagePath)
                }
                viewModel.updateTransaction(
                    editing.copy(
                        amount = amount,
                        category = finalCategory,
                        description = finalDesc,
                        imagePath = attachedImagePath,
                        isExpense = isExpense
                    )
                )
                Toast.makeText(requireContext(), "Transaksi berhasil diperbarui", Toast.LENGTH_SHORT).show()
            } else {
                viewModel.addTransaction(
                    Transaction(
                        amount = amount,
                        category = finalCategory,
                        description = finalDesc,
                        imagePath = attachedImagePath,
                        isExpense = isExpense
                    )
                )
                val msg = if (isExpense) "Pengeluaran berhasil dicatat" else "Pemasukan berhasil dicatat"
                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
            }
            sheet.dismiss()
        }

        sheet.setOnDismissListener {
            onPhotoSelectedCallback = null
            if (!isSaved && attachedImagePath != null && attachedImagePath != originalImagePath) {
                ImageStorageHelper.deleteImageIfExists(attachedImagePath)
            }
        }

        sheet.show()
    }

    private fun showTransactionDetailSheet(transaction: Transaction) {
        val detailBinding = DialogTransactionDetailBinding.inflate(layoutInflater)
        val sheet = BottomSheetDialog(requireContext())
        sheet.setContentView(detailBinding.root)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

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

        sheet.setOnDismissListener {
            pendingDetailTxId = null
            onPhotoSelectedCallback = null
        }

        sheet.show()
    }

    private fun showSetupBudgetDialog() {
        val sheetBinding = DialogSetupBudgetBinding.inflate(layoutInflater)
        val sheet = BottomSheetDialog(requireContext())
        sheet.setContentView(sheetBinding.root)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val context = requireContext()
        val colorBorderSoft = ContextCompat.getColor(context, R.color.border_soft)
        val colorPrimary = ContextCompat.getColor(context, R.color.primary)
        val colorAccent = ContextCompat.getColor(context, R.color.accent)

        val existing = viewModel.latestBudget.value
        var selectedCycleType = existing?.cycleType ?: CycleType.BULANAN
        var selectedWeekday = if (existing?.cycleType == CycleType.MINGGUAN) {
            existing.paydayDay.coerceIn(1, 7)
        } else {
            1
        }
        var pickedCustomDateMillis = if (existing != null && DateUtils.getDaysUntil(existing.nextPayday) >= 1) {
            existing.nextPayday
        } else {
            DateUtils.addDaysFrom(14)
        }

        var expandedCategory: SheetCategory? = null

        fun setExpandedCategory(target: SheetCategory?, animate: Boolean = true) {
            expandedCategory = target
            if (animate) {
                TransitionManager.beginDelayedTransition(sheetBinding.layoutSheetContainer)
            }

            val isSchedule = target == SheetCategory.SCHEDULE
            val isBudget = target == SheetCategory.BUDGET
            val isCurrent = target == SheetCategory.CURRENT
            val isProtected = target == SheetCategory.PROTECTED

            sheetBinding.bodyCatSchedule.visibility = if (isSchedule) View.VISIBLE else View.GONE
            sheetBinding.tvArrowSchedule.text = if (isSchedule) "▾" else "▸"
            sheetBinding.cardCatSchedule.strokeColor = if (isSchedule) colorPrimary else colorBorderSoft

            sheetBinding.bodyCatBudget.visibility = if (isBudget) View.VISIBLE else View.GONE
            sheetBinding.tvArrowBudget.text = if (isBudget) "▾" else "▸"
            sheetBinding.cardCatBudget.strokeColor = if (isBudget) colorPrimary else colorBorderSoft

            sheetBinding.bodyCatCurrent.visibility = if (isCurrent) View.VISIBLE else View.GONE
            sheetBinding.tvArrowCurrent.text = if (isCurrent) "▾" else "▸"
            sheetBinding.cardCatCurrent.strokeColor = if (isCurrent) colorAccent else colorBorderSoft

            sheetBinding.bodyCatProtected.visibility = if (isProtected) View.VISIBLE else View.GONE
            sheetBinding.tvArrowProtected.text = if (isProtected) "▾" else "▸"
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
            val previewStatus = when {
                usableNow <= 0.0 || dailyAllowance < 15000.0 -> FinancialStatus.DARURAT
                dailyAllowance < 35000.0 -> FinancialStatus.WASPADA
                else -> FinancialStatus.SULTAN
            }

            val bgRes = when (previewStatus) {
                FinancialStatus.SULTAN -> R.drawable.bg_status_card
                FinancialStatus.WASPADA -> R.drawable.bg_status_waspada
                FinancialStatus.DARURAT -> R.drawable.bg_status_darurat
            }
            sheetBinding.layoutLivePreview.setBackgroundResource(bgRes)
            sheetBinding.tvPreviewBadge.text = previewStatus.label
            sheetBinding.tvPreviewDaily.text = "${CurrencyFormatter.format(dailyAllowance)} / hari"
            sheetBinding.tvPreviewDetail.text =
                "Uang siap pakai ${CurrencyFormatter.format(usableNow)} untuk $daysLeft hari ke depan"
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
                    sheetBinding.tvPeriodicBudgetLabel.text = "Uang Kiriman Bulanan"
                    sheetBinding.tvPeriodicBudgetSub.text = "Nominal rutin yang diterima setiap bulan"
                    sheetBinding.tilBudget.hint = "Nominal kiriman bulanan"
                }
                CycleType.DUA_MINGGUAN -> {
                    sheetBinding.tvPeriodicBudgetLabel.text = "Uang Kiriman 2 Mingguan"
                    sheetBinding.tvPeriodicBudgetSub.text = "Nominal rutin yang diterima tiap 2 minggu"
                    sheetBinding.tilBudget.hint = "Nominal kiriman 2 mingguan"
                }
                CycleType.MINGGUAN -> {
                    sheetBinding.tvPeriodicBudgetLabel.text = "Uang Kiriman Mingguan"
                    sheetBinding.tvPeriodicBudgetSub.text = "Nominal rutin yang diterima setiap minggu"
                    sheetBinding.tilBudget.hint = "Nominal kiriman mingguan"
                }
                else -> {
                    sheetBinding.tvPeriodicBudgetLabel.text = "Jumlah Uang Kiriman"
                    sheetBinding.tvPeriodicBudgetSub.text = "Nominal rutin yang diterima setiap siklus"
                    sheetBinding.tilBudget.hint = "Nominal kiriman per siklus"
                }
            }
            updateLiveSimulation()
        }

        CurrencyFormatter.attachThousandSeparator(sheetBinding.etBudget) {
            sheetBinding.tilBudget.error = null
            updateLiveSimulation()
        }
        CurrencyFormatter.attachThousandSeparator(sheetBinding.etCurrentBalance) {
            sheetBinding.tilCurrentBalance.error = null
            updateLiveSimulation()
        }
        CurrencyFormatter.attachThousandSeparator(sheetBinding.etBrankas) {
            updateLiveSimulation()
        }
        CurrencyFormatter.attachThousandSeparator(sheetBinding.etFixedCost) {
            updateLiveSimulation()
        }

        sheetBinding.etPayday.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                sheetBinding.tilPaydayDay.error = null
                updateLiveSimulation()
            }
        })

        sheetBinding.etCustomInterval.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                sheetBinding.tilCustomInterval.error = null
                updateLiveSimulation()
            }
        })

        if (existing != null) {
            sheetBinding.tvSheetTitle.text = "Edit Uang & Siklus"
            sheetBinding.etBudget.setText(CurrencyFormatter.formatPlainNumber(existing.totalBudget))
            val currentLiveMoney = viewModel.liveTotalMoney.value ?: existing.currentBalance
            sheetBinding.etCurrentBalance.setText(CurrencyFormatter.formatPlainNumber(currentLiveMoney))

            if (existing.brankasAmount > 0.0) {
                sheetBinding.etBrankas.setText(CurrencyFormatter.formatPlainNumber(existing.brankasAmount))
            }
            if (existing.fixedCostAmount > 0.0) {
                sheetBinding.etFixedCost.setText(CurrencyFormatter.formatPlainNumber(existing.fixedCostAmount))
            }

            when (existing.cycleType) {
                CycleType.DUA_MINGGUAN -> {
                    sheetBinding.chipCycleDuaMingguan.isChecked = true
                    sheetBinding.etPayday.setText("1")
                    sheetBinding.etCustomInterval.setText("14")
                }
                CycleType.MINGGUAN -> {
                    sheetBinding.chipCycleMingguan.isChecked = true
                    sheetBinding.etPayday.setText("1")
                    sheetBinding.etCustomInterval.setText("7")
                    when (selectedWeekday) {
                        1 -> sheetBinding.chipDaySenin.isChecked = true
                        2 -> sheetBinding.chipDaySelasa.isChecked = true
                        3 -> sheetBinding.chipDayRabu.isChecked = true
                        4 -> sheetBinding.chipDayKamis.isChecked = true
                        5 -> sheetBinding.chipDayJumat.isChecked = true
                        6 -> sheetBinding.chipDaySabtu.isChecked = true
                        7 -> sheetBinding.chipDayMinggu.isChecked = true
                    }
                }
                CycleType.CUSTOM -> {
                    sheetBinding.chipCycleCustom.isChecked = true
                    sheetBinding.etPayday.setText("1")
                    sheetBinding.etCustomInterval.setText(existing.cycleIntervalDays.coerceAtLeast(1).toString())
                }
                else -> {
                    sheetBinding.chipCycleBulanan.isChecked = true
                    sheetBinding.etPayday.setText(existing.paydayDay.coerceIn(1, 31).toString())
                    sheetBinding.etCustomInterval.setText("10")
                }
            }
        } else {
            sheetBinding.etPayday.setText("1")
            sheetBinding.etCustomInterval.setText("10")
        }

        setExpandedCategory(null, animate = false)
        updateCycleScheduleUI()

        sheetBinding.headerCatSchedule.setOnClickListener { toggleCategory(SheetCategory.SCHEDULE) }
        sheetBinding.headerCatBudget.setOnClickListener { toggleCategory(SheetCategory.BUDGET) }
        sheetBinding.headerCatCurrent.setOnClickListener { toggleCategory(SheetCategory.CURRENT) }
        sheetBinding.headerCatProtected.setOnClickListener { toggleCategory(SheetCategory.PROTECTED) }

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
            updateLiveSimulation()
        }
        sheetBinding.chipOffset7.setOnClickListener {
            pickedCustomDateMillis = DateUtils.addDaysFrom(7)
            updateLiveSimulation()
        }
        sheetBinding.chipOffset10.setOnClickListener {
            pickedCustomDateMillis = DateUtils.addDaysFrom(10)
            updateLiveSimulation()
        }
        sheetBinding.chipOffset14.setOnClickListener {
            pickedCustomDateMillis = DateUtils.addDaysFrom(14)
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

        sheet.show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        onPhotoSelectedCallback = null
        _binding = null
    }

    companion object {
        private const val KEY_PENDING_CAMERA_PATH = "pending_camera_path"
        private const val KEY_PENDING_DETAIL_TX_ID = "pending_detail_tx_id"
        private const val PREFS_DASHBOARD_UI = "kossaku_dashboard_ui"
        private const val KEY_BALANCE_MASKED = "balance_masked"
    }
}
