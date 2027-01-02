package com.bumbuhabang.kossaku.ui.target

import android.content.res.Configuration
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.GridLayoutManager
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.databinding.FragmentTargetBinding
import com.bumbuhabang.kossaku.ui.KosSakuDialog
import com.bumbuhabang.kossaku.ui.UiDraftViewModel
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.ui.dashboard.DashboardViewModel
import com.bumbuhabang.kossaku.ui.view.RollingNumberTextView
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.switchmaterial.SwitchMaterial

class TargetFragment : Fragment() {

    private var _binding: FragmentTargetBinding? = null
    private val binding get() = _binding!!
    private val targetViewModel: TargetViewModel by activityViewModels()
    private val dashboardViewModel: DashboardViewModel by activityViewModels()
    private val uiDraftViewModel: UiDraftViewModel by activityViewModels()
    private lateinit var targetAdapter: TargetAdapter

    private var allTargetsCache: List<SavingsTarget> = emptyList()
    private var activeDialog: android.app.Dialog? = null
    private var captureActiveDialogDraft: (() -> Unit)? = null
    private var isDismissingForConfigChange: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTargetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerView()
        setupListeners()
        observeData()

        binding.fabAddTarget.isExtended = true
        UiMotion.attachPressBounce(
            binding.btnSaveDailyToTarget,
            binding.fabAddTarget
        )
        UiMotion.springEntranceFromBottom(binding.fabAddTarget, offsetDp = 24f, delayMs = 80L)

        view.post { restorePendingTargetDialog() }
    }

    private fun setupRecyclerView() {
        targetAdapter = TargetAdapter(
            onOpenDetail = { target, cardView -> showPocketDetailSheet(target, cardView) }
        )
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        binding.rvTargets.apply {
            layoutManager = GridLayoutManager(requireContext(), if (isLandscape) 3 else 2)
            adapter = targetAdapter
        }
    }

    private fun setupListeners() {
        binding.fabAddTarget.setOnClickListener { showAddTargetDialog() }
        binding.btnSaveDailyToTarget.setOnClickListener { showSaveDailyDialog() }

        // Morph Extended FAB while scrolling
        binding.scrollTargets.setOnScrollChangeListener(
            NestedScrollView.OnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                val dy = scrollY - oldScrollY
                if (dy > 14 && scrollY > 40) {
                    UiMotion.morphExtendedFab(binding.fabAddTarget, expanded = false)
                } else if (dy < -10 || scrollY <= 24) {
                    UiMotion.morphExtendedFab(binding.fabAddTarget, expanded = true)
                }
            }
        )
    }

    private fun restorePendingTargetDialog() {
        if (!isAdded || _binding == null || activeDialog?.isShowing == true) return
        val addDraft = uiDraftViewModel.activeAddTargetDraft
        if (addDraft != null) {
            val editingId = addDraft.editingTargetId
            if (editingId != null) {
                val target = targetViewModel.allTargets.value?.firstOrNull { it.id == editingId }
                if (target != null) {
                    showAddTargetDialog(editing = target, restoringDraft = addDraft)
                }
            } else {
                showAddTargetDialog(editing = null, restoringDraft = addDraft)
            }
            return
        }
        val savingDraft = uiDraftViewModel.activeAddSavingDraft
        if (savingDraft != null) {
            val target = targetViewModel.allTargets.value?.firstOrNull { it.id == savingDraft.targetId }
            if (target != null) {
                showPocketMoneySheet(target, isWithdraw = savingDraft.isWithdraw, restoringDraft = savingDraft)
            }
        }
    }

    private fun observeData() {
        targetViewModel.allTargets.observe(viewLifecycleOwner) { targets ->
            allTargetsCache = targets
            updateHeroSummary(targets)
            renderPockets(targets)
            restorePendingTargetDialog()
        }

        dashboardViewModel.latestBudget.observe(viewLifecycleOwner) { budget ->
            if (budget != null) {
                dashboardViewModel.calculateFinancials(budget)
            }
        }

        dashboardViewModel.allTransactions.observe(viewLifecycleOwner) {
            dashboardViewModel.latestBudget.value?.let { budget ->
                dashboardViewModel.calculateFinancials(budget)
            }
        }

        dashboardViewModel.remainingToday.observe(viewLifecycleOwner) { remaining ->
            UiMotion.animateCurrencyText(binding.tvDailyRemainingForTarget, remaining)
            binding.btnSaveDailyToTarget.isEnabled = remaining > 0.0
            binding.btnSaveDailyToTarget.alpha = if (remaining > 0.0) 1f else 0.55f
        }
    }

    private fun updateHeroSummary(targets: List<SavingsTarget>) {
        val totalSaved = targets.sumOf { it.savedAmount.coerceAtLeast(0.0) }
        val totalGoal = targets.sumOf { it.targetAmount.coerceAtLeast(0.0) }
        val overallPercent = if (totalGoal > 0.0) {
            ((totalSaved / totalGoal) * 100).toInt().coerceIn(0, 100)
        } else {
            0
        }

        binding.tvPocketCountBadge.text = "${targets.size} Kantong"
        UiMotion.animateCurrencyText(binding.tvTotalPocketBalance, totalSaved)
        binding.tvTotalPocketTargetInfo.text = if (totalGoal > 0.0) {
            "Terkumpul $overallPercent% dari target ${CurrencyFormatter.format(totalGoal)}"
        } else {
            "Buat kantong untuk memisahkan uang sesuai tujuan"
        }
        UiMotion.animateProgress(binding.progressTotalPocket, overallPercent)
    }

    private fun renderPockets(targets: List<SavingsTarget>) {
        binding.tvPocketListTitle.text = "Daftar kantongmu (${targets.size})"
        targetAdapter.submitList(targets)

        val isEmpty = targets.isEmpty()
        if (isEmpty) {
            UiMotion.morphExtendedFab(binding.fabAddTarget, expanded = true)
        }
        binding.layoutEmptyTargets.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.rvTargets.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    private fun showPocketDetailSheet(target: SavingsTarget, sourceCardView: View? = null) {
        val sheet = BottomSheetDialog(requireContext(), R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        val view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_pocket_detail, null)
        sheet.setContentView(view)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val tvName = view.findViewById<TextView>(R.id.tvDetailPocketName)
        val tvGroup = view.findViewById<TextView>(R.id.tvDetailPocketGroup)
        val tvPercent = view.findViewById<TextView>(R.id.tvDetailPocketPercent)
        val tvSaved = view.findViewById<RollingNumberTextView>(R.id.tvDetailPocketSaved)
        val tvRemaining = view.findViewById<TextView>(R.id.tvDetailPocketRemaining)
        val progress = view.findViewById<ProgressBar>(R.id.progressDetailPocket)
        val cardBalance = view.findViewById<View>(R.id.cardDetailPocketBalance)

        val tileTopUp = view.findViewById<LinearLayout>(R.id.tilePocketDetailTopUp)
        val tileWithdraw = view.findViewById<LinearLayout>(R.id.tilePocketDetailWithdraw)
        val tileTransfer = view.findViewById<LinearLayout>(R.id.tilePocketDetailTransfer)
        val btnEdit = view.findViewById<ImageButton>(R.id.btnDetailPocketEdit)
        val btnDelete = view.findViewById<ImageButton>(R.id.btnDetailPocketDelete)
        val btnClose = view.findViewById<ImageButton>(R.id.btnClosePocketDetail)
        val btnDone = view.findViewById<MaterialButton>(R.id.btnDetailPocketDone)

        val percent = if (target.targetAmount > 0.0) {
            ((target.savedAmount / target.targetAmount) * 100).toInt().coerceIn(0, 100)
        } else 0
        val remainingNeeded = (target.targetAmount - target.savedAmount).coerceAtLeast(0.0)

        tvName.text = target.name
        val purpose = target.iconEmoji.trim()
        if (purpose.isNotBlank()) {
            tvGroup.visibility = View.VISIBLE
            tvGroup.text = purpose
        } else {
            tvGroup.visibility = View.GONE
        }
        tvPercent.text = if (target.isCompleted) "Tercapai" else "$percent%"
        tvSaved.snapText(CurrencyFormatter.format(target.savedAmount))
        tvRemaining.text = if (remainingNeeded <= 0.0) {
            "Target ${CurrencyFormatter.format(target.targetAmount)} sudah tercapai!"
        } else {
            "Target ${CurrencyFormatter.format(target.targetAmount)} · Kurang ${CurrencyFormatter.format(remainingNeeded)}"
        }
        UiMotion.animateProgress(progress, percent)

        tileWithdraw.isEnabled = target.savedAmount > 0.0
        tileWithdraw.alpha = if (target.savedAmount > 0.0) 1f else 0.45f

        val otherPockets = allTargetsCache.filter { it.id != target.id }
        val canTransferFromHere = target.savedAmount > 0.0 && otherPockets.isNotEmpty()
        tileTransfer.isEnabled = canTransferFromHere
        tileTransfer.alpha = if (canTransferFromHere) 1f else 0.45f

        UiMotion.attachPressBounce(tileTopUp, tileWithdraw, tileTransfer, btnDone, pressedScale = 0.95f)

        tileTopUp.setOnClickListener {
            UiMotion.dismissDialogWithExit(sheet, view) {
                showPocketMoneySheet(target, isWithdraw = false)
            }
        }
        tileWithdraw.setOnClickListener {
            UiMotion.dismissDialogWithExit(sheet, view) {
                showPocketMoneySheet(target, isWithdraw = true)
            }
        }
        tileTransfer.setOnClickListener {
            UiMotion.dismissDialogWithExit(sheet, view) {
                showTransferTargetPicker(fromTarget = target)
            }
        }
        btnEdit.setOnClickListener {
            UiMotion.dismissDialogWithExit(sheet, view) {
                showAddTargetDialog(editing = target)
            }
        }
        btnDelete.setOnClickListener {
            UiMotion.dismissDialogWithExit(sheet, view) {
                confirmDeletePocket(target, sourceCardView)
            }
        }
        btnClose.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, view) }
        btnDone.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, view) }

        UiMotion.animateStaggerViews(
            listOf(cardBalance, tileTopUp, tileWithdraw, tileTransfer, btnDone),
            baseDelayMs = 45L,
            stepDelayMs = 35L,
            offsetDp = 12f
        )

        activeDialog = sheet
        sheet.setOnDismissListener {
            if (activeDialog === sheet) activeDialog = null
        }
        sheet.show()
    }

    private fun confirmDeletePocket(target: SavingsTarget, sourceCardView: View? = null) {
        KosSakuDialog.showConfirm(
            context = requireContext(),
            title = "Hapus Kantong?",
            message = "Kantong ini beserta catatan progresnya akan dihapus permanen dari daftar kantongmu.",
            iconRes = R.drawable.ic_delete,
            tone = KosSakuDialog.Tone.DANGER,
            highlightLabel = target.iconEmoji.ifBlank { "Kantong Saku" },
            highlightValue = "${target.name} • ${CurrencyFormatter.format(target.savedAmount)}",
            positiveText = getString(R.string.hapus),
            onPositive = {
                UiMotion.animateItemExit(sourceCardView) {
                    targetViewModel.deleteTarget(target)
                    if (isAdded) {
                        Toast.makeText(requireContext(), "Kantong dihapus", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            negativeText = getString(R.string.batal)
        )
    }

    private fun showSaveDailyDialog() {
        val remainingToday = dashboardViewModel.remainingToday.value ?: 0.0
        val pockets = allTargetsCache

        if (remainingToday <= 0.0) {
            Toast.makeText(requireContext(), "Tidak ada sisa jatah hari ini", Toast.LENGTH_SHORT).show()
            return
        }
        if (pockets.isEmpty()) {
            Toast.makeText(requireContext(), "Buat kantong uang terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }

        val options = pockets.map { pocket ->
            KosSakuDialog.PickerOption(
                title = pocket.name,
                subtitle = pocket.iconEmoji.ifBlank { "Kantong Saku" },
                badgeText = CurrencyFormatter.format(pocket.savedAmount),
                iconRes = R.drawable.ic_wallet,
                tone = KosSakuDialog.Tone.PRIMARY,
                onClick = {
                    binding.btnSaveDailyToTarget.isEnabled = false
                    targetViewModel.addSaving(pocket, remainingToday, deductFromDailyBudget = true)
                    Toast.makeText(
                        requireContext(),
                        "Sisa jatah harian dipindahkan ke ${pocket.name}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }

        KosSakuDialog.showPicker(
            context = requireContext(),
            title = "Simpan Sisa Jatah Harian",
            subtitle = "Pilih kantong tujuan untuk ${CurrencyFormatter.format(remainingToday)}",
            headerIconRes = R.drawable.ic_income_in,
            options = options
        )
    }

    private fun showTransferTargetPicker(fromTarget: SavingsTarget) {
        val destinations = allTargetsCache.filter { it.id != fromTarget.id }
        if (destinations.isEmpty()) {
            Toast.makeText(requireContext(), "Belum ada kantong tujuan lain", Toast.LENGTH_SHORT).show()
            return
        }

        val options = destinations.map { dest ->
            KosSakuDialog.PickerOption(
                title = dest.name,
                subtitle = dest.iconEmoji.ifBlank { "Kantong Saku" },
                badgeText = CurrencyFormatter.format(dest.savedAmount),
                iconRes = R.drawable.ic_swap_horiz,
                tone = KosSakuDialog.Tone.PRIMARY,
                onClick = {
                    showTransferAmountDialog(fromTarget, dest)
                }
            )
        }

        KosSakuDialog.showPicker(
            context = requireContext(),
            title = "Pindahkan ke Kantong",
            subtitle = "Dari ${fromTarget.name} (Saldo ${CurrencyFormatter.format(fromTarget.savedAmount)})",
            headerIconRes = R.drawable.ic_swap_horiz,
            options = options
        )
    }

    private fun showTransferAmountDialog(fromTarget: SavingsTarget, toTarget: SavingsTarget) {
        val sheet = BottomSheetDialog(requireContext(), R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        val view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_saving, null)
        sheet.setContentView(view)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val tvTitle = view.findViewById<TextView>(R.id.tvDialogSavingTitle)
        val tvSubtitle = view.findViewById<TextView>(R.id.tvDialogSavingSubtitle)
        val etAmount = view.findViewById<EditText>(R.id.etSavingAmount)
        val switchAffect = view.findViewById<SwitchMaterial>(R.id.switchSavingAffectBudget)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseSavingSheet)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancelSaving)
        val btnConfirm = view.findViewById<MaterialButton>(R.id.btnConfirmSaving)

        tvTitle.text = "Pindah ke ${toTarget.name}"
        tvSubtitle.text = "Dari ${fromTarget.name} · Tersedia ${CurrencyFormatter.format(fromTarget.savedAmount)}"
        switchAffect.visibility = View.GONE
        btnConfirm.text = "Pindahkan Saldo"

        CurrencyFormatter.attachThousandSeparator(etAmount)
        bindQuickAmountChips(view, etAmount, maxAmount = fromTarget.savedAmount)

        btnClose.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, view) }
        btnCancel.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, view) }
        btnConfirm.setOnClickListener {
            val amount = CurrencyFormatter.parsePlainNumber(etAmount.text?.toString()) ?: 0.0
            if (amount <= 0.0) {
                Toast.makeText(requireContext(), "Masukkan nominal pemindahan", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (amount > fromTarget.savedAmount) {
                Toast.makeText(
                    requireContext(),
                    "Saldo ${fromTarget.name} tidak cukup (maks ${CurrencyFormatter.format(fromTarget.savedAmount)})",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            targetViewModel.transferBetweenPockets(fromTarget, toTarget, amount)
            Toast.makeText(
                requireContext(),
                "${CurrencyFormatter.format(amount)} dipindah ke ${toTarget.name}",
                Toast.LENGTH_SHORT
            ).show()
            UiMotion.dismissDialogWithExit(sheet, view)
        }

        activeDialog = sheet
        sheet.setOnDismissListener {
            if (activeDialog === sheet) activeDialog = null
        }
        sheet.show()
    }

    private fun showAddTargetDialog(
        editing: SavingsTarget? = null,
        restoringDraft: UiDraftViewModel.AddTargetDraft? = null
    ) {
        val sheet = BottomSheetDialog(requireContext(), R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_add_target, null)
        sheet.setContentView(dialogView)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val tvTitle = dialogView.findViewById<TextView>(R.id.tvDialogTargetTitle)
        val tvSubtitle = dialogView.findViewById<TextView>(R.id.tvDialogTargetSubtitle)
        val etName = dialogView.findViewById<EditText>(R.id.etTargetName)
        val etPurpose = dialogView.findViewById<EditText>(R.id.etTargetPurpose)
        val etAmount = dialogView.findViewById<EditText>(R.id.etTargetAmount)
        val etSaved = dialogView.findViewById<EditText>(R.id.etTargetSavedAmount)
        val btnClose = dialogView.findViewById<ImageButton>(R.id.btnCloseAddTarget)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancelAddTarget)
        val btnSave = dialogView.findViewById<MaterialButton>(R.id.btnSaveAddTarget)

        UiMotion.attachPressBounce(btnCancel, btnSave, pressedScale = 0.95f)

        val draft = restoringDraft ?: if (editing != null) {
            UiDraftViewModel.AddTargetDraft(
                editingTargetId = editing.id,
                nameText = editing.name,
                amountText = CurrencyFormatter.formatPlainNumber(editing.targetAmount),
                savedAmountText = if (editing.savedAmount > 0.0) {
                    CurrencyFormatter.formatPlainNumber(editing.savedAmount)
                } else {
                    "0"
                },
                selectedTag = editing.iconEmoji.trim()
            )
        } else {
            UiDraftViewModel.AddTargetDraft()
        }
        uiDraftViewModel.activeAddTargetDraft = draft
        uiDraftViewModel.activeAddSavingDraft = null

        if (editing != null) {
            tvTitle.text = "Edit Kantong"
            tvSubtitle.text = "Perbarui nama kantong, tujuan, target, atau saldo saat ini"
            btnSave.text = "Simpan Perubahan"
        } else {
            tvTitle.text = "Buat Kantong Baru"
            tvSubtitle.text = "Tulis sendiri nama kantong dan tujuan penyimpanannya"
            btnSave.text = "Simpan Kantong"
        }

        etName.setText(draft.nameText)
        etName.setSelection(draft.nameText.length)
        etPurpose.setText(draft.selectedTag)
        etPurpose.setSelection(draft.selectedTag.length)
        if (draft.amountText.isNotEmpty()) {
            etAmount.setText(draft.amountText)
            etAmount.setSelection(draft.amountText.length)
        }
        if (draft.savedAmountText.isNotEmpty()) {
            etSaved.setText(draft.savedAmountText)
            etSaved.setSelection(draft.savedAmountText.length)
        }

        CurrencyFormatter.attachThousandSeparator(etAmount) {
            draft.amountText = etAmount.text?.toString().orEmpty()
        }
        CurrencyFormatter.attachThousandSeparator(etSaved) {
            draft.savedAmountText = etSaved.text?.toString().orEmpty()
        }
        etName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                draft.nameText = s?.toString().orEmpty()
            }
        })
        etPurpose.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                draft.selectedTag = s?.toString().orEmpty()
            }
        })

        btnClose.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, dialogView) }
        btnCancel.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, dialogView) }

        btnSave.setOnClickListener {
            val name = etName.text.toString().trim()
            val purpose = etPurpose.text.toString().trim()
            val amount = CurrencyFormatter.parsePlainNumber(etAmount.text?.toString()) ?: 0.0
            val savedVal = CurrencyFormatter.parsePlainNumber(etSaved.text?.toString()) ?: 0.0

            if (name.isBlank() || amount <= 0.0) {
                Toast.makeText(
                    requireContext(),
                    "Isi nama kantong dan target alokasi dengan benar",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            if (editing != null) {
                targetViewModel.updateTarget(editing, name, amount, savedVal, purpose)
                Toast.makeText(requireContext(), "Kantong berhasil diperbarui", Toast.LENGTH_SHORT).show()
            } else {
                targetViewModel.addTarget(name, amount, purpose, initialSaved = savedVal)
                Toast.makeText(requireContext(), "Kantong \"$name\" berhasil dibuat", Toast.LENGTH_SHORT).show()
            }
            UiMotion.dismissDialogWithExit(sheet, dialogView)
        }

        captureActiveDialogDraft = {
            draft.nameText = etName.text?.toString().orEmpty()
            draft.selectedTag = etPurpose.text?.toString().orEmpty()
            draft.amountText = etAmount.text?.toString().orEmpty()
            draft.savedAmountText = etSaved.text?.toString().orEmpty()
        }
        activeDialog = sheet

        sheet.setOnDismissListener {
            if (activeDialog === sheet) {
                activeDialog = null
                captureActiveDialogDraft = null
            }
            if (!isDismissingForConfigChange) {
                uiDraftViewModel.activeAddTargetDraft = null
            }
        }
        sheet.show()
    }

    private fun showPocketMoneySheet(
        target: SavingsTarget,
        isWithdraw: Boolean,
        restoringDraft: UiDraftViewModel.AddSavingDraft? = null
    ) {
        if (isWithdraw && target.savedAmount <= 0.0) {
            Toast.makeText(requireContext(), "Saldo kantong ini masih Rp 0", Toast.LENGTH_SHORT).show()
            return
        }

        val sheet = BottomSheetDialog(requireContext(), R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_add_saving, null)
        sheet.setContentView(dialogView)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val tvTitle = dialogView.findViewById<TextView>(R.id.tvDialogSavingTitle)
        val tvSubtitle = dialogView.findViewById<TextView>(R.id.tvDialogSavingSubtitle)
        val etAmount = dialogView.findViewById<EditText>(R.id.etSavingAmount)
        val switchAffect = dialogView.findViewById<SwitchMaterial>(R.id.switchSavingAffectBudget)
        val btnClose = dialogView.findViewById<ImageButton>(R.id.btnCloseSavingSheet)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancelSaving)
        val btnConfirm = dialogView.findViewById<MaterialButton>(R.id.btnConfirmSaving)

        UiMotion.attachPressBounce(btnCancel, btnConfirm, pressedScale = 0.95f)

        val draft = restoringDraft ?: UiDraftViewModel.AddSavingDraft(
            targetId = target.id,
            isWithdraw = isWithdraw,
            affectDailyOrExpense = isWithdraw
        )
        uiDraftViewModel.activeAddSavingDraft = draft
        uiDraftViewModel.activeAddTargetDraft = null

        if (isWithdraw) {
            tvTitle.text = "Pakai / Tarik ${target.name}"
            tvSubtitle.text = "Saldo tersedia: ${CurrencyFormatter.format(target.savedAmount)}"
            switchAffect.text = "Catat juga ke Riwayat Pengeluaran"
            btnConfirm.text = "Pakai Dana"
        } else {
            tvTitle.text = "Isi ${target.name}"
            tvSubtitle.text = "Saldo saat ini: ${CurrencyFormatter.format(target.savedAmount)} / ${CurrencyFormatter.format(target.targetAmount)}"
            switchAffect.text = "Ambil dari sisa jatah hari ini"
            btnConfirm.text = "Isi Kantong"
        }
        switchAffect.isChecked = draft.affectDailyOrExpense

        if (draft.amountText.isNotEmpty()) {
            etAmount.setText(draft.amountText)
            etAmount.setSelection(draft.amountText.length)
        }

        CurrencyFormatter.attachThousandSeparator(etAmount) {
            draft.amountText = etAmount.text?.toString().orEmpty()
        }
        bindQuickAmountChips(
            dialogView,
            etAmount,
            maxAmount = if (isWithdraw) target.savedAmount else null
        )

        switchAffect.setOnCheckedChangeListener { _, isChecked ->
            draft.affectDailyOrExpense = isChecked
        }

        btnClose.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, dialogView) }
        btnCancel.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, dialogView) }

        btnConfirm.setOnClickListener {
            val amount = CurrencyFormatter.parsePlainNumber(etAmount.text?.toString()) ?: 0.0
            if (amount <= 0.0) {
                Toast.makeText(requireContext(), "Masukkan nominal yang valid", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (isWithdraw) {
                if (amount > target.savedAmount) {
                    Toast.makeText(
                        requireContext(),
                        "Saldo tidak cukup (maks ${CurrencyFormatter.format(target.savedAmount)})",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                targetViewModel.withdrawFromPocket(
                    target = target,
                    amount = amount,
                    recordAsExpense = switchAffect.isChecked
                )
                Toast.makeText(
                    requireContext(),
                    "${CurrencyFormatter.format(amount)} diambil dari ${target.name}",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                targetViewModel.addSaving(
                    target = target,
                    amount = amount,
                    deductFromDailyBudget = switchAffect.isChecked
                )
                val newTotal = target.savedAmount + amount
                if (target.targetAmount > 0.0 && newTotal >= target.targetAmount) {
                    Toast.makeText(
                        requireContext(),
                        "Target kantong \"${target.name}\" tercapai!",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(requireContext(), "Saldo kantong ditambahkan", Toast.LENGTH_SHORT).show()
                }
            }
            UiMotion.dismissDialogWithExit(sheet, dialogView)
        }

        captureActiveDialogDraft = {
            draft.amountText = etAmount.text?.toString().orEmpty()
            draft.affectDailyOrExpense = switchAffect.isChecked
        }
        activeDialog = sheet

        sheet.setOnDismissListener {
            if (activeDialog === sheet) {
                activeDialog = null
                captureActiveDialogDraft = null
            }
            if (!isDismissingForConfigChange) {
                uiDraftViewModel.activeAddSavingDraft = null
            }
        }
        sheet.show()
    }

    private fun bindQuickAmountChips(root: View, etAmount: EditText, maxAmount: Double? = null) {
        val pairs = listOf(
            R.id.chipQuickAmt10k to 10_000.0,
            R.id.chipQuickAmt20k to 20_000.0,
            R.id.chipQuickAmt50k to 50_000.0,
            R.id.chipQuickAmt100k to 100_000.0
        )
        pairs.forEach { (id, value) ->
            root.findViewById<Chip>(id).setOnClickListener {
                val safeVal = if (maxAmount != null) minOf(value, maxAmount) else value
                if (safeVal > 0.0) {
                    val formatted = CurrencyFormatter.formatPlainNumber(safeVal)
                    etAmount.setText(formatted)
                    etAmount.setSelection(formatted.length)
                }
            }
        }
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
        _binding = null
    }
}
