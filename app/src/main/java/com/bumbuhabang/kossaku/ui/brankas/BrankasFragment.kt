package com.bumbuhabang.kossaku.ui.brankas

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.databinding.FragmentBrankasBinding
import com.bumbuhabang.kossaku.ui.dashboard.DashboardViewModel
import com.bumbuhabang.kossaku.ui.target.TargetViewModel
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.bumbuhabang.kossaku.util.DateUtils

class BrankasFragment : Fragment() {

    private var _binding: FragmentBrankasBinding? = null
    private val binding get() = _binding!!
    private val dashboardViewModel: DashboardViewModel by activityViewModels()
    private val targetViewModel: TargetViewModel by activityViewModels()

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
        observeData()

        binding.btnToggleLock.setOnClickListener { handleToggleLock() }
        binding.tileBrankasToggle.setOnClickListener { handleToggleLock() }
        binding.btnEditBrankas.setOnClickListener { showEditBrankasDialog() }
        binding.tileBrankasEdit.setOnClickListener { showEditBrankasDialog() }
        binding.btnMoveToTarget.setOnClickListener { handleMoveToTarget() }
        binding.tileBrankasMove.setOnClickListener { handleMoveToTarget() }
    }

    private fun observeData() {
        dashboardViewModel.latestBudget.observe(viewLifecycleOwner) { budget ->
            if (budget != null) {
                binding.tvBrankasAmount.text = CurrencyFormatter.format(budget.brankasAmount)
                binding.tvFixedCostAmount.text =
                    "Biaya Tetap: ${CurrencyFormatter.format(budget.fixedCostAmount)}"

                val daysLeft = DateUtils.getDaysUntil(budget.nextPayday)
                binding.tvBrankasStatus.text = if (budget.brankasAmount > 0) {
                    "Diamankan hingga ${DateUtils.formatDate(budget.nextPayday)} ($daysLeft hari lagi)"
                } else {
                    "Belum ada dana di brankas"
                }

                if (budget.isBrankasLocked) {
                    binding.ivLockIcon.setImageResource(R.drawable.ic_brankas)
                    binding.tvBrankasLockTitle.text = "Brankas\nterkunci"
                    binding.btnToggleLock.text = "Buka Kunci"
                } else {
                    binding.ivLockIcon.setImageResource(R.drawable.ic_lock_open)
                    binding.tvBrankasLockTitle.text = "Brankas\nterbuka"
                    binding.btnToggleLock.text = "Kunci Lagi"
                }

                val canMove = budget.brankasAmount > 0
                binding.btnMoveToTarget.isEnabled = canMove
                binding.tileBrankasMove.alpha = if (canMove) 1.0f else 0.45f
                dashboardViewModel.calculateFinancials(budget)
            } else {
                binding.ivLockIcon.setImageResource(R.drawable.ic_brankas)
                binding.tvBrankasLockTitle.text = "Brankas dana"
                binding.tvBrankasAmount.text = "Rp 0"
                binding.tvFixedCostAmount.text = "Biaya Tetap: Rp 0"
                binding.tvBrankasStatus.text = "Atur uang & siklus terlebih dahulu di Ringkasan"
                binding.btnMoveToTarget.isEnabled = false
                binding.tileBrankasMove.alpha = 0.45f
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
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Buka Kunci Brankas")
                .setMessage("Brankas ini dikunci agar aman sampai kiriman berikutnya. Buka kunci sekarang?")
                .setPositiveButton("Buka Kunci") { _, _ ->
                    dashboardViewModel.toggleBrankasLock(budget)
                    Toast.makeText(requireContext(), "Brankas dibuka", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(R.string.batal, null)
                .show()
        } else {
            dashboardViewModel.toggleBrankasLock(budget)
            Toast.makeText(requireContext(), "Brankas dikunci kembali", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showEditBrankasDialog() {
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

        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_edit_brankas, null)

        val etBrankas = dialogView.findViewById<EditText>(R.id.etBrankasAmount)
        val etFixedCost = dialogView.findViewById<EditText>(R.id.etFixedCostAmount)

        CurrencyFormatter.attachThousandSeparator(etBrankas)
        CurrencyFormatter.attachThousandSeparator(etFixedCost)

        etBrankas.setText(CurrencyFormatter.formatPlainNumber(budget.brankasAmount))
        etFixedCost.setText(CurrencyFormatter.formatPlainNumber(budget.fixedCostAmount))

        MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .setPositiveButton(R.string.simpan) { _, _ ->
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
                        return@setPositiveButton
                    }
                    dashboardViewModel.updateBrankas(budget, brankas, fixedCost)
                    Toast.makeText(requireContext(), "Brankas diperbarui", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.batal, null)
            .show()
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
            Toast.makeText(requireContext(), "Buat target tabungan terlebih dahulu di tab Target", Toast.LENGTH_SHORT).show()
            return
        }

        val names = activeTargets.map { it.name }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Pindahkan ${CurrencyFormatter.format(budget.brankasAmount)} ke Target")
            .setItems(names) { _, which ->
                val target = activeTargets[which]
                targetViewModel.addSaving(target, budget.brankasAmount, deductFromDailyBudget = false)
                dashboardViewModel.transferBrankasToTarget(budget)
                Toast.makeText(
                    requireContext(),
                    "Dana brankas dipindahkan ke ${target.name}",
                    Toast.LENGTH_LONG
                ).show()
            }
            .setNegativeButton(R.string.batal, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
