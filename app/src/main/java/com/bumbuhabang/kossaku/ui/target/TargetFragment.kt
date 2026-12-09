package com.bumbuhabang.kossaku.ui.target

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.databinding.FragmentTargetBinding
import com.bumbuhabang.kossaku.ui.dashboard.DashboardViewModel
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.google.android.material.chip.ChipGroup

class TargetFragment : Fragment() {

    private var _binding: FragmentTargetBinding? = null
    private val binding get() = _binding!!
    private val targetViewModel: TargetViewModel by activityViewModels()
    private val dashboardViewModel: DashboardViewModel by activityViewModels()
    private lateinit var targetAdapter: TargetAdapter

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
        observeData()

        binding.fabAddTarget.setOnClickListener { showAddTargetDialog() }
        binding.btnSaveDailyToTarget.setOnClickListener { showSaveDailyDialog() }
    }

    private fun setupRecyclerView() {
        targetAdapter = TargetAdapter(
            onAddSaving = { target -> showAddSavingDialog(target) },
            onDelete = { target ->
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Hapus Target")
                    .setMessage("Hapus target \"${target.name}\"?")
                    .setPositiveButton(R.string.hapus) { _, _ ->
                        targetViewModel.deleteTarget(target)
                        Toast.makeText(requireContext(), "Target dihapus", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton(R.string.batal, null)
                    .show()
            }
        )
        binding.rvTargets.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = targetAdapter
        }
    }

    private fun observeData() {
        targetViewModel.allTargets.observe(viewLifecycleOwner) { targets ->
            targetAdapter.submitList(targets)
            binding.tvEmptyTargets.visibility =
                if (targets.isEmpty()) View.VISIBLE else View.GONE
            binding.rvTargets.visibility =
                if (targets.isEmpty()) View.GONE else View.VISIBLE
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
            binding.tvDailyRemainingForTarget.text = CurrencyFormatter.format(remaining)
            binding.btnSaveDailyToTarget.isEnabled = remaining > 0
        }
    }

    private fun showSaveDailyDialog() {
        val remainingToday = dashboardViewModel.remainingToday.value ?: 0.0
        val activeTargets = targetViewModel.allTargets.value?.filter { !it.isCompleted }.orEmpty()

        if (remainingToday <= 0) {
            Toast.makeText(requireContext(), "Tidak ada sisa jatah hari ini", Toast.LENGTH_SHORT).show()
            return
        }
        if (activeTargets.isEmpty()) {
            Toast.makeText(requireContext(), "Buat target tabungan terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }

        val names = activeTargets.map { it.name }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Simpan ${CurrencyFormatter.format(remainingToday)} ke Target")
            .setItems(names) { _, which ->
                val chosen = activeTargets[which]
                binding.btnSaveDailyToTarget.isEnabled = false
                targetViewModel.addSaving(chosen, remainingToday, deductFromDailyBudget = true)
                Toast.makeText(
                    requireContext(),
                    "Sisa jatah harian disimpan ke ${chosen.name}",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton(R.string.batal, null)
            .show()
    }

    private fun showAddTargetDialog() {
        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_add_target, null)

        val etName = dialogView.findViewById<EditText>(R.id.etTargetName)
        val etAmount = dialogView.findViewById<EditText>(R.id.etTargetAmount)
        val chipGroup = dialogView.findViewById<ChipGroup>(R.id.chipGroupEmoji)

        CurrencyFormatter.attachThousandSeparator(etAmount)

        var selectedTag = "Elektronik"
        chipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                selectedTag = when (checkedIds[0]) {
                    R.id.chipLaptop -> "Elektronik"
                    R.id.chipHeadset -> "Audio"
                    R.id.chipPhone -> "Gadget"
                    R.id.chipShoe -> "Pakaian"
                    R.id.chipBag -> "Kuliah"
                    else -> "Lainnya"
                }
            }
        }

        MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .setPositiveButton(R.string.simpan) { _, _ ->
                val name = etName.text.toString().trim()
                val amount = CurrencyFormatter.parsePlainNumber(etAmount.text?.toString()) ?: 0.0

                if (name.isNotBlank() && amount > 0) {
                    targetViewModel.addTarget(name, amount, selectedTag)
                    Toast.makeText(requireContext(), "Target berhasil ditambahkan", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(requireContext(), "Isi nama dan target nominal dengan benar", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.batal, null)
            .show()
    }

    private fun showAddSavingDialog(target: SavingsTarget) {
        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_add_saving, null)

        val tvTitle = dialogView.findViewById<TextView>(R.id.tvDialogSavingTitle)
        val etAmount = dialogView.findViewById<EditText>(R.id.etSavingAmount)
        CurrencyFormatter.attachThousandSeparator(etAmount)
        tvTitle.text = "Tabung ke ${target.name}"

        MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .setPositiveButton(R.string.simpan) { _, _ ->
                val amount = CurrencyFormatter.parsePlainNumber(etAmount.text?.toString()) ?: 0.0
                if (amount > 0) {
                    targetViewModel.addSaving(target, amount, deductFromDailyBudget = false)
                    val newTotal = target.savedAmount + amount
                    if (newTotal >= target.targetAmount) {
                        Toast.makeText(requireContext(), "Target \"${target.name}\" tercapai", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(requireContext(), "Tabungan ditambahkan", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(requireContext(), "Masukkan nominal yang valid", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.batal, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
