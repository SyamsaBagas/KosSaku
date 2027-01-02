package com.bumbuhabang.kossaku.ui.brankas

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import com.bumbuhabang.kossaku.ui.KosSakuDialog
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.databinding.FragmentBrankasBinding
import com.bumbuhabang.kossaku.ui.PageTransitionNavigator
import com.bumbuhabang.kossaku.ui.UiDraftViewModel
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.ui.dashboard.DashboardViewModel
import com.bumbuhabang.kossaku.ui.target.TargetViewModel
import com.bumbuhabang.kossaku.util.BudgetCalculator
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.bumbuhabang.kossaku.util.DateUtils

class BrankasFragment : Fragment() {

    private var _binding: FragmentBrankasBinding? = null
    private val binding get() = _binding!!
    private val dashboardViewModel: DashboardViewModel by activityViewModels()
    private val targetViewModel: TargetViewModel by activityViewModels()
    private val uiDraftViewModel: UiDraftViewModel by activityViewModels()
    private var activeDialog: android.app.Dialog? = null
    private var captureActiveDialogDraft: (() -> Unit)? = null
    private var isDismissingForConfigChange: Boolean = false
    private var lastBrankasLockedState: Boolean? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBrankasBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        UiMotion.attachPressBounce(
            binding.tileBrankasToggle,
            binding.tileBrankasEdit,
            binding.tileBrankasMove,
            binding.tileBrankasUseSaku,
            binding.btnBrankasGoSetup
        )
        observeData()

        binding.btnToggleLock.setOnClickListener { handleToggleLock() }
        binding.tileBrankasToggle.setOnClickListener { handleToggleLock() }
        binding.btnEditBrankas.setOnClickListener { showEditBrankasDialog() }
        binding.tileBrankasEdit.setOnClickListener { showEditBrankasDialog() }
        binding.btnMoveToTarget.setOnClickListener { handleMoveToTarget() }
        binding.tileBrankasMove.setOnClickListener { handleMoveToTarget() }
        binding.btnUseBrankasToSaku.setOnClickListener { handleUseBrankasToSaku() }
        binding.tileBrankasUseSaku.setOnClickListener { handleUseBrankasToSaku() }
        binding.btnBrankasGoSetup.setOnClickListener {
            uiDraftViewModel.pendingOpenSetupBudget = true
            PageTransitionNavigator.navigateToTab(findNavController(), R.id.nav_dashboard)
        }
    }

    private fun observeData() {
        dashboardViewModel.latestBudget.observe(viewLifecycleOwner) { budget ->
            if (budget != null) {
                binding.cardBrankasNeedSetup.visibility = View.GONE
                UiMotion.animateCurrencyText(binding.tvBrankasAmount, budget.brankasAmount)
                binding.tvFixedCostAmount.text =
                    "Biaya Tetap: ${CurrencyFormatter.format(budget.fixedCostAmount)}"

                val daysLeft = DateUtils.getDaysUntil(budget.nextPayday)
                binding.tvBrankasStatus.text = if (budget.brankasAmount > 0) {
                    "Diamankan hingga ${DateUtils.formatDate(budget.nextPayday)} ($daysLeft hari lagi)"
                } else {
                    "Belum ada dana di brankas"
                }

                val lockChanged = lastBrankasLockedState != null &&
                    lastBrankasLockedState != budget.isBrankasLocked
                lastBrankasLockedState = budget.isBrankasLocked

                if (budget.isBrankasLocked) {
                    binding.ivLockIcon.setImageResource(R.drawable.ic_brankas)
                    binding.tvBrankasLockTitle.text = "Brankas\nterkunci"
                    binding.btnToggleLock.text = "Buka Kunci"
                } else {
                    binding.ivLockIcon.setImageResource(R.drawable.ic_lock_open)
                    binding.tvBrankasLockTitle.text = "Brankas\nterbuka"
                    binding.btnToggleLock.text = "Kunci Lagi"
                }
                if (lockChanged) {
                    UiMotion.popIcon(binding.ivLockIcon)
                }

                val canMove = budget.brankasAmount > 0
                binding.btnMoveToTarget.isEnabled = canMove
                binding.tileBrankasMove.alpha = if (canMove) 1.0f else 0.45f
                binding.btnUseBrankasToSaku.isEnabled = canMove
                binding.tileBrankasUseSaku.alpha = if (canMove) 1.0f else 0.45f
                dashboardViewModel.calculateFinancials(budget)

                val draft = uiDraftViewModel.activeEditBrankasDraft
                if (isAdded && _binding != null && activeDialog?.isShowing != true && draft != null) {
                    showEditBrankasDialog(draft)
                }
            } else {
                lastBrankasLockedState = null
                binding.cardBrankasNeedSetup.visibility = View.VISIBLE
                binding.ivLockIcon.setImageResource(R.drawable.ic_brankas)
                binding.tvBrankasLockTitle.text = "Brankas dana"
                UiMotion.resetCurrencyTracking(binding.tvBrankasAmount)
                binding.tvBrankasAmount.text = "Rp 0"
                binding.tvFixedCostAmount.text = "Biaya Tetap: Rp 0"
                binding.tvBrankasStatus.text = "Atur uang & siklus terlebih dahulu di Ringkasan"
                binding.btnMoveToTarget.isEnabled = false
                binding.tileBrankasMove.alpha = 0.45f
                binding.btnUseBrankasToSaku.isEnabled = false
                binding.tileBrankasUseSaku.alpha = 0.45f
            }
        }

        targetViewModel.allTargets.observe(viewLifecycleOwner) { }
        dashboardViewModel.liveTotalMoney.observe(viewLifecycleOwner) { }
        dashboardViewModel.allTransactions.observe(viewLifecycleOwner) {
            dashboardViewModel.latestBudget.value?.let { budget ->
                dashboardViewModel.calculateFinancials(budget)
            }
        }
    }

    private fun handleToggleLock() {
        val budget = dashboardViewModel.latestBudget.value
        if (budget == null) {
            Toast.makeText(requireContext(), "Atur uang & siklus terlebih dahulu di Ringkasan", Toast.LENGTH_SHORT).show()
            return
        }

        if (budget.isBrankasLocked) {
            KosSakuDialog.showConfirm(
                context = requireContext(),
                title = "Buka Kunci Brankas?",
                message = "Brankas ini dikunci agar dana wajib dan darurat tetap aman sampai kiriman berikutnya. Buka kunci sekarang?",
                iconRes = R.drawable.ic_lock_open,
                tone = KosSakuDialog.Tone.WARNING,
                highlightLabel = "Saldo Diamankan",
                highlightValue = CurrencyFormatter.format(budget.brankasAmount),
                positiveText = "Buka Kunci",
                onPositive = {
                    dashboardViewModel.toggleBrankasLock(budget)
                    Toast.makeText(requireContext(), "Brankas dibuka", Toast.LENGTH_SHORT).show()
                },
                negativeText = getString(R.string.batal)
            )
        } else {
            dashboardViewModel.toggleBrankasLock(budget)
            Toast.makeText(requireContext(), "Brankas dikunci kembali", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showEditBrankasDialog(
        restoringDraft: UiDraftViewModel.EditBrankasDraft? = null
    ) {
        val budget = dashboardViewModel.latestBudget.value
        if (budget == null) {
            Toast.makeText(requireContext(), "Atur uang & siklus terlebih dahulu di Ringkasan", Toast.LENGTH_SHORT).show()
            return
        }

        if (budget.isBrankasLocked) {
            Toast.makeText(
                requireContext(),
                "Brankas sedang dikunci. Buka kunci terlebih dahulu untuk mengubah nominal.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val sheet = BottomSheetDialog(requireContext(), R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_edit_brankas, null)
        sheet.setContentView(dialogView)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val etBrankas = dialogView.findViewById<EditText>(R.id.etBrankasAmount)
        val etFixedCost = dialogView.findViewById<EditText>(R.id.etFixedCostAmount)
        val btnClose = dialogView.findViewById<ImageButton>(R.id.btnCloseEditBrankas)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancelEditBrankas)
        val btnSave = dialogView.findViewById<MaterialButton>(R.id.btnSaveEditBrankas)

        val draft = restoringDraft ?: UiDraftViewModel.EditBrankasDraft(
            brankasText = CurrencyFormatter.formatPlainNumber(budget.brankasAmount),
            fixedCostText = CurrencyFormatter.formatPlainNumber(budget.fixedCostAmount)
        )
        uiDraftViewModel.activeEditBrankasDraft = draft

        if (draft.brankasText.isNotEmpty()) {
            etBrankas.setText(draft.brankasText)
            etBrankas.setSelection(draft.brankasText.length)
        }
        if (draft.fixedCostText.isNotEmpty()) {
            etFixedCost.setText(draft.fixedCostText)
            etFixedCost.setSelection(draft.fixedCostText.length)
        }

        CurrencyFormatter.attachThousandSeparator(etBrankas) {
            draft.brankasText = etBrankas.text?.toString().orEmpty()
        }
        CurrencyFormatter.attachThousandSeparator(etFixedCost) {
            draft.fixedCostText = etFixedCost.text?.toString().orEmpty()
        }

        UiMotion.attachPressBounce(btnCancel, btnSave)
        btnClose.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, dialogView) }
        btnCancel.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, dialogView) }
        btnSave.setOnClickListener {
            val brankas = CurrencyFormatter.parsePlainNumber(etBrankas.text?.toString()) ?: 0.0
            val fixedCost = CurrencyFormatter.parsePlainNumber(etFixedCost.text?.toString()) ?: 0.0
            val maxAvailable = dashboardViewModel.liveTotalMoney.value ?: budget.currentBalance

            if (brankas >= 0 && fixedCost >= 0) {
                if (brankas + fixedCost > maxAvailable) {
                    Toast.makeText(
                        requireContext(),
                        "Brankas + biaya tetap melebihi sisa uang saat ini (${CurrencyFormatter.format(maxAvailable)})",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }
                dashboardViewModel.updateBrankas(budget, brankas, fixedCost)
                Toast.makeText(requireContext(), "Brankas diperbarui", Toast.LENGTH_SHORT).show()
                sheet.dismiss()
            }
        }

        captureActiveDialogDraft = {
            draft.brankasText = etBrankas.text?.toString().orEmpty()
            draft.fixedCostText = etFixedCost.text?.toString().orEmpty()
        }
        activeDialog = sheet

        sheet.setOnDismissListener {
            if (activeDialog === sheet) {
                activeDialog = null
                captureActiveDialogDraft = null
            }
            if (!isDismissingForConfigChange) {
                uiDraftViewModel.activeEditBrankasDraft = null
            }
        }
        sheet.show()
    }

    private fun handleMoveToTarget() {
        val budget = dashboardViewModel.latestBudget.value ?: return
        if (budget.isBrankasLocked) {
            Toast.makeText(
                requireContext(),
                "Buka kunci brankas terlebih dahulu sebelum memindahkan dana",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (budget.brankasAmount <= 0) {
            Toast.makeText(requireContext(), "Dana brankas kosong", Toast.LENGTH_SHORT).show()
            return
        }

        val activeTargets = targetViewModel.allTargets.value?.filter { !it.isCompleted }.orEmpty()
        if (activeTargets.isEmpty()) {
            Toast.makeText(requireContext(), "Buat kantong uang terlebih dahulu di tab Kantong", Toast.LENGTH_SHORT).show()
            return
        }

        val options = activeTargets.map { target ->
            val purpose = target.iconEmoji.ifBlank { "Kantong Saku" }
            KosSakuDialog.PickerOption(
                title = target.name,
                subtitle = purpose,
                badgeText = CurrencyFormatter.format(target.savedAmount),
                iconRes = R.drawable.ic_target,
                tone = KosSakuDialog.Tone.PRIMARY,
                onClick = {
                    targetViewModel.addSaving(target, budget.brankasAmount, deductFromDailyBudget = false)
                    dashboardViewModel.transferBrankasToTarget(budget)
                    Toast.makeText(
                        requireContext(),
                        "Dana brankas dipindahkan ke ${target.name}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            )
        }
        KosSakuDialog.showPicker(
            context = requireContext(),
            title = "Pindahkan ke Kantong",
            subtitle = "Pilih kantong tujuan untuk dana ${CurrencyFormatter.format(budget.brankasAmount)}",
            headerIconRes = R.drawable.ic_swap_horiz,
            options = options
        )
    }

    private fun handleUseBrankasToSaku() {
        val budget = dashboardViewModel.latestBudget.value
        if (budget == null) {
            Toast.makeText(
                requireContext(),
                "Atur uang & siklus terlebih dahulu di Ringkasan",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (budget.brankasAmount <= 0.0) {
            Toast.makeText(requireContext(), "Dana brankas kosong", Toast.LENGTH_SHORT).show()
            return
        }

        BrankasEmergencyDialog.showDisburseDialog(
            context = requireContext(),
            availableBrankas = budget.brankasAmount,
            isBrankasLocked = budget.isBrankasLocked
        ) { amount, mode ->
            dashboardViewModel.useBrankasForSpending(amount, mode) { actual ->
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
