package com.bumbuhabang.kossaku.ui.target

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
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
import androidx.recyclerview.widget.RecyclerView
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.databinding.FragmentTargetBinding
import com.bumbuhabang.kossaku.ui.UiDraftViewModel
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.ui.dashboard.DashboardViewModel
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.google.android.material.chip.ChipGroup

class TargetFragment : Fragment() {

    private var _binding: FragmentTargetBinding? = null
    private val binding get() = _binding!!
    private val targetViewModel: TargetViewModel by activityViewModels()
    private val dashboardViewModel: DashboardViewModel by activityViewModels()
    private val uiDraftViewModel: UiDraftViewModel by activityViewModels()
    private lateinit var targetAdapter: TargetAdapter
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
        observeData()

        binding.fabAddTarget.isExtended = true
        UiMotion.attachPressBounce(
            binding.btnSaveDailyToTarget,
            binding.fabAddTarget,
            binding.btnEmptyAddTarget
        )
        binding.fabAddTarget.setOnClickListener { showAddTargetDialog() }
        binding.btnEmptyAddTarget.setOnClickListener { showAddTargetDialog() }
        binding.btnSaveDailyToTarget.setOnClickListener { showSaveDailyDialog() }

        binding.rvTargets.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 8 && binding.fabAddTarget.isExtended) {
                    binding.fabAddTarget.shrink()
                } else if (dy < -8 && !binding.fabAddTarget.isExtended) {
                    binding.fabAddTarget.extend()
                }
            }
        })

        view.post { restorePendingTargetDialog() }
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
                showAddSavingDialog(target, savingDraft)
            }
        }
    }

    private fun setupRecyclerView() {
        targetAdapter = TargetAdapter(
            onAddSaving = { target -> showAddSavingDialog(target) },
            onEdit = { target -> showAddTargetDialog(editing = target) },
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
            if (targets.isEmpty()) {
                if (binding.fabAddTarget.isLaidOut) binding.fabAddTarget.extend()
                else binding.fabAddTarget.isExtended = true
            }
            binding.layoutEmptyTargets.visibility =
                if (targets.isEmpty()) View.VISIBLE else View.GONE
            binding.tvEmptyTargets.visibility =
                if (targets.isEmpty()) View.VISIBLE else View.GONE
            binding.rvTargets.visibility =
                if (targets.isEmpty()) View.GONE else View.VISIBLE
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

    private fun showAddTargetDialog(
        editing: SavingsTarget? = null,
        restoringDraft: UiDraftViewModel.AddTargetDraft? = null
    ) {
        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_add_target, null)

        val tvTitle = dialogView.findViewById<TextView>(R.id.tvDialogTargetTitle)
        val tvSubtitle = dialogView.findViewById<TextView>(R.id.tvDialogTargetSubtitle)
        val etName = dialogView.findViewById<EditText>(R.id.etTargetName)
        val etAmount = dialogView.findViewById<EditText>(R.id.etTargetAmount)
        val tilSaved = dialogView.findViewById<View>(R.id.tilTargetSavedAmount)
        val etSaved = dialogView.findViewById<EditText>(R.id.etTargetSavedAmount)
        val chipGroup = dialogView.findViewById<ChipGroup>(R.id.chipGroupEmoji)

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
                selectedTag = editing.iconEmoji.ifBlank { "Elektronik" }
            )
        } else {
            UiDraftViewModel.AddTargetDraft()
        }
        uiDraftViewModel.activeAddTargetDraft = draft
        uiDraftViewModel.activeAddSavingDraft = null

        if (editing != null) {
            tvTitle.text = "Edit Target Tabungan"
            tvSubtitle.text = "Perbarui nama barang, target nominal, atau saldo terkumpul"
            tilSaved.visibility = View.VISIBLE
        } else {
            tilSaved.visibility = View.GONE
        }

        var selectedTag = draft.selectedTag

        etName.setText(draft.nameText)
        etName.setSelection(draft.nameText.length)
        if (draft.amountText.isNotEmpty()) {
            etAmount.setText(draft.amountText)
            etAmount.setSelection(draft.amountText.length)
        }
        if (editing != null && draft.savedAmountText.isNotEmpty()) {
            etSaved.setText(draft.savedAmountText)
            etSaved.setSelection(draft.savedAmountText.length)
        }
        val tagChipId = when (selectedTag) {
            "Audio" -> R.id.chipHeadset
            "Gadget" -> R.id.chipPhone
            "Pakaian" -> R.id.chipShoe
            "Kuliah" -> R.id.chipBag
            "Lainnya" -> R.id.chipStar
            else -> R.id.chipLaptop
        }
        chipGroup.check(tagChipId)

        CurrencyFormatter.attachThousandSeparator(etAmount) {
            draft.amountText = etAmount.text?.toString().orEmpty()
        }
        if (editing != null) {
            CurrencyFormatter.attachThousandSeparator(etSaved) {
                draft.savedAmountText = etSaved.text?.toString().orEmpty()
            }
        }
        etName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                draft.nameText = s?.toString().orEmpty()
            }
        })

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
                draft.selectedTag = selectedTag
            }
        }

        val positiveTextRes = R.string.simpan
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .setPositiveButton(positiveTextRes) { _, _ ->
                val name = etName.text.toString().trim()
                val amount = CurrencyFormatter.parsePlainNumber(etAmount.text?.toString()) ?: 0.0

                if (name.isNotBlank() && amount > 0) {
                    if (editing != null) {
                        val savedVal = CurrencyFormatter.parsePlainNumber(etSaved.text?.toString()) ?: 0.0
                        targetViewModel.updateTarget(editing, name, amount, savedVal, selectedTag)
                        Toast.makeText(requireContext(), "Target berhasil diperbarui", Toast.LENGTH_SHORT).show()
                    } else {
                        targetViewModel.addTarget(name, amount, selectedTag)
                        Toast.makeText(requireContext(), "Target berhasil ditambahkan", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(requireContext(), "Isi nama dan target nominal dengan benar", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.batal, null)
            .create()

        captureActiveDialogDraft = {
            draft.nameText = etName.text?.toString().orEmpty()
            draft.amountText = etAmount.text?.toString().orEmpty()
            if (editing != null) {
                draft.savedAmountText = etSaved.text?.toString().orEmpty()
            }
            draft.selectedTag = selectedTag
        }
        activeDialog = dialog

        dialog.setOnDismissListener {
            if (activeDialog === dialog) {
                activeDialog = null
                captureActiveDialogDraft = null
            }
            if (!isDismissingForConfigChange) {
                uiDraftViewModel.activeAddTargetDraft = null
            }
        }
        dialog.show()
    }

    private fun showAddSavingDialog(
        target: SavingsTarget,
        restoringDraft: UiDraftViewModel.AddSavingDraft? = null
    ) {
        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_add_saving, null)

        val tvTitle = dialogView.findViewById<TextView>(R.id.tvDialogSavingTitle)
        val etAmount = dialogView.findViewById<EditText>(R.id.etSavingAmount)
        tvTitle.text = "Tabung ke ${target.name}"

        val draft = restoringDraft ?: UiDraftViewModel.AddSavingDraft(targetId = target.id)
        uiDraftViewModel.activeAddSavingDraft = draft
        uiDraftViewModel.activeAddTargetDraft = null

        if (draft.amountText.isNotEmpty()) {
            etAmount.setText(draft.amountText)
            etAmount.setSelection(draft.amountText.length)
        }

        CurrencyFormatter.attachThousandSeparator(etAmount) {
            draft.amountText = etAmount.text?.toString().orEmpty()
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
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
            .create()

        captureActiveDialogDraft = {
            draft.amountText = etAmount.text?.toString().orEmpty()
        }
        activeDialog = dialog

        dialog.setOnDismissListener {
            if (activeDialog === dialog) {
                activeDialog = null
                captureActiveDialogDraft = null
            }
            if (!isDismissingForConfigChange) {
                uiDraftViewModel.activeAddSavingDraft = null
            }
        }
        dialog.show()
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
