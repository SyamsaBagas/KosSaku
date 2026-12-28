package com.bumbuhabang.kossaku.ui.menu

import android.content.res.Configuration
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.model.CustomMenuItem
import com.bumbuhabang.kossaku.data.model.MenuItem
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.databinding.FragmentMenuBinding
import com.bumbuhabang.kossaku.ui.PageTransitionNavigator
import com.bumbuhabang.kossaku.ui.UiDraftViewModel
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.ui.brankas.BrankasEmergencyDialog
import com.bumbuhabang.kossaku.ui.dashboard.DashboardViewModel
import com.bumbuhabang.kossaku.util.BudgetCalculator
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.bumbuhabang.kossaku.util.MenuDataProvider
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial

class MenuFragment : Fragment() {

    private var _binding: FragmentMenuBinding? = null
    private val binding get() = _binding!!
    private val viewModel: DashboardViewModel by activityViewModels()
    private val uiDraftViewModel: UiDraftViewModel by activityViewModels()
    private lateinit var menuAdapter: MenuAdapter
    private var currentBudget: Double = 0.0
    private var selectedCategory: String = "semua"
    private var searchQuery: String = ""
    private var customMenuItems: List<MenuItem> = emptyList()
    private var activeDialog: android.app.Dialog? = null
    private var captureActiveDialogDraft: (() -> Unit)? = null
    private var isDismissingForConfigChange: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMenuBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        selectedCategory = uiDraftViewModel.menuSelectedCategory
        searchQuery = uiDraftViewModel.menuSearchQuery
        binding.layoutMenuSearchBox.visibility =
            if (uiDraftViewModel.isMenuSearchVisible) View.VISIBLE else View.GONE
        binding.switchAffordableOnly.isChecked = uiDraftViewModel.menuAffordableOnly

        setupRecyclerView()
        setupTabs()
        setupListeners()
        UiMotion.attachPressBounce(
            binding.btnAddCustomMenu,
            binding.btnMenuSetupBudget,
            binding.btnResetMenuFilter
        )
        observeData()

        view.post {
            val draft = uiDraftViewModel.activeAddCustomMenuDraft
            if (isAdded && _binding != null && activeDialog?.isShowing != true && draft != null) {
                showAddCustomMenuDialog(draft)
            }
        }
    }

    private fun setupRecyclerView() {
        menuAdapter = MenuAdapter(
            onLogMenu = { menu -> logMenuExpense(menu) },
            onDeleteCustomMenu = { menu -> confirmDeleteCustomMenu(menu) }
        )
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        binding.rvMenuItems.apply {
            layoutManager = if (isLandscape) {
                GridLayoutManager(requireContext(), 2)
            } else {
                LinearLayoutManager(requireContext())
            }
            adapter = menuAdapter
        }
    }

    private fun setupTabs() {
        val initialChipId = when (selectedCategory) {
            "tanggal_tua" -> R.id.chipMenuTanggalTua
            "sarapan" -> R.id.chipMenuSarapan
            "makan_siang" -> R.id.chipMenuSiang
            "makan_malam" -> R.id.chipMenuMalam
            "snack" -> R.id.chipMenuSnack
            else -> R.id.chipMenuAll
        }
        binding.chipGroupMenuCategory.check(initialChipId)

        binding.chipGroupMenuCategory.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedCategory = when (checkedIds.firstOrNull()) {
                R.id.chipMenuTanggalTua -> "tanggal_tua"
                R.id.chipMenuSarapan -> "sarapan"
                R.id.chipMenuSiang -> "makan_siang"
                R.id.chipMenuMalam -> "makan_malam"
                R.id.chipMenuSnack -> "snack"
                else -> "semua"
            }
            uiDraftViewModel.menuSelectedCategory = selectedCategory
            applyFilter()
        }
    }

    private fun setupListeners() {
        binding.switchAffordableOnly.setOnCheckedChangeListener { _, isChecked ->
            uiDraftViewModel.menuAffordableOnly = isChecked
            applyFilter()
        }

        binding.etSearchMenu.setText(searchQuery)
        binding.etSearchMenu.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString()?.trim().orEmpty()
                uiDraftViewModel.menuSearchQuery = searchQuery
                applyFilter()
            }
        })

        binding.btnToggleMenuSearch.setOnClickListener {
            val isShown = binding.layoutMenuSearchBox.visibility == View.VISIBLE
            binding.layoutMenuSearchBox.visibility = if (isShown) View.GONE else View.VISIBLE
            uiDraftViewModel.isMenuSearchVisible = !isShown
            if (!isShown) {
                binding.etSearchMenu.requestFocus()
            } else {
                binding.etSearchMenu.setText("")
            }
        }

        binding.btnAddCustomMenu.setOnClickListener {
            showAddCustomMenuDialog()
        }

        binding.btnMenuSetupBudget.setOnClickListener {
            uiDraftViewModel.pendingOpenSetupBudget = true
            PageTransitionNavigator.navigateToTab(findNavController(), R.id.nav_dashboard)
        }

        binding.btnResetMenuFilter.setOnClickListener {
            binding.etSearchMenu.setText("")
            binding.chipGroupMenuCategory.check(R.id.chipMenuAll)
            binding.switchAffordableOnly.isChecked = false
            applyFilter()
        }
    }

    private fun showAddCustomMenuDialog(
        restoringDraft: UiDraftViewModel.AddCustomMenuDraft? = null
    ) {
        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_add_custom_menu, null)

        val etName = dialogView.findViewById<EditText>(R.id.etCustomMenuName)
        val etPrice = dialogView.findViewById<EditText>(R.id.etCustomMenuPrice)
        val chipGroup = dialogView.findViewById<ChipGroup>(R.id.chipGroupCustomMenuCat)
        val switchHemat = dialogView.findViewById<SwitchMaterial>(R.id.switchCustomTanggalTua)

        val draft = restoringDraft ?: UiDraftViewModel.AddCustomMenuDraft()
        uiDraftViewModel.activeAddCustomMenuDraft = draft

        var chosenCategory = draft.category

        etName.setText(draft.nameText)
        etName.setSelection(draft.nameText.length)
        if (draft.priceText.isNotEmpty()) {
            etPrice.setText(draft.priceText)
            etPrice.setSelection(draft.priceText.length)
        }
        val catChipId = when (chosenCategory) {
            "sarapan" -> R.id.chipCustomSarapan
            "makan_malam" -> R.id.chipCustomMalam
            "snack" -> R.id.chipCustomSnack
            else -> R.id.chipCustomSiang
        }
        chipGroup.check(catChipId)
        switchHemat.isChecked = draft.isTanggalTua

        CurrencyFormatter.attachThousandSeparator(etPrice) {
            draft.priceText = etPrice.text?.toString().orEmpty()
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
                chosenCategory = when (checkedIds[0]) {
                    R.id.chipCustomSarapan -> "sarapan"
                    R.id.chipCustomMalam -> "makan_malam"
                    R.id.chipCustomSnack -> "snack"
                    else -> "makan_siang"
                }
                draft.category = chosenCategory
            }
        }
        switchHemat.setOnCheckedChangeListener { _, isChecked ->
            draft.isTanggalTua = isChecked
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .setPositiveButton(R.string.simpan) { _, _ ->
                val name = etName.text?.toString()?.trim().orEmpty()
                val price = CurrencyFormatter.parsePlainNumber(etPrice.text?.toString()) ?: 0.0
                if (name.isBlank() || price <= 0.0) {
                    Toast.makeText(requireContext(), "Isi nama dan harga menu dengan benar", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                viewModel.addCustomMenu(
                    CustomMenuItem(
                        name = name,
                        price = price,
                        category = chosenCategory,
                        isTanggalTua = switchHemat.isChecked
                    )
                )
                Toast.makeText(requireContext(), "Menu \"$name\" ditambahkan", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.batal, null)
            .create()

        captureActiveDialogDraft = {
            draft.nameText = etName.text?.toString().orEmpty()
            draft.priceText = etPrice.text?.toString().orEmpty()
            draft.category = chosenCategory
            draft.isTanggalTua = switchHemat.isChecked
        }
        activeDialog = dialog

        dialog.setOnDismissListener {
            if (activeDialog === dialog) {
                activeDialog = null
                captureActiveDialogDraft = null
            }
            if (!isDismissingForConfigChange) {
                uiDraftViewModel.activeAddCustomMenuDraft = null
            }
        }
        dialog.show()
    }

    private fun confirmDeleteCustomMenu(menu: MenuItem) {
        val id = menu.customId ?: return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Hapus Menu Custom")
            .setMessage("Hapus \"${menu.name}\" dari daftar menu?")
            .setPositiveButton(R.string.hapus) { _, _ ->
                viewModel.deleteCustomMenu(id)
                Toast.makeText(requireContext(), "Menu dihapus", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.batal, null)
            .show()
    }

    private fun applyFilter() {
        val affordableOnly = binding.switchAffordableOnly.isChecked
        val hasBudget = viewModel.latestBudget.value != null
        menuAdapter.updateAllowanceContext(currentBudget, hasBudget)
        val menus = MenuDataProvider.filterMenus(
            category = selectedCategory,
            maxBudget = currentBudget,
            affordableOnly = affordableOnly,
            customMenus = customMenuItems,
            searchQuery = searchQuery,
            hasBudgetConfigured = hasBudget
        )
        menuAdapter.submitList(menus)
        val isEmpty = menus.isEmpty()
        if (isEmpty) {
            binding.tvEmptyMenu.text = if (hasBudget && affordableOnly && currentBudget <= 0.0) {
                "Sisa jatah hari ini sudah habis (Rp 0).\nKetuk tombol di bawah untuk tetap melihat semua menu."
            } else {
                "Tidak ada menu yang sesuai filter saat ini.\nUbah pencarian atau matikan filter jatah harian."
            }
        }
        binding.tvEmptyMenu.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.btnResetMenuFilter.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.rvMenuItems.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    private fun observeData() {
        viewModel.remainingToday.observe(viewLifecycleOwner) { remainingAllowance ->
            currentBudget = remainingAllowance
            if (viewModel.latestBudget.value != null) {
                UiMotion.animateCurrencyText(binding.tvMenuBudget, remainingAllowance)
            } else {
                UiMotion.resetCurrencyTracking(binding.tvMenuBudget)
                binding.tvMenuBudget.text = "Belum diatur"
            }
            binding.tvMenuModeBadge.visibility =
                if (viewModel.latestBudget.value != null && remainingAllowance < 20000.0) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
            applyFilter()
        }

        viewModel.latestBudget.observe(viewLifecycleOwner) { budget ->
            if (budget != null) {
                binding.btnMenuSetupBudget.visibility = View.GONE
                viewModel.calculateFinancials(budget)
            } else {
                currentBudget = 0.0
                UiMotion.resetCurrencyTracking(binding.tvMenuBudget)
                binding.tvMenuBudget.text = "Belum diatur"
                binding.tvMenuModeBadge.visibility = View.GONE
                binding.btnMenuSetupBudget.visibility = View.VISIBLE
                applyFilter()
            }
        }

        viewModel.allTransactions.observe(viewLifecycleOwner) {
            viewModel.latestBudget.value?.let { budget ->
                viewModel.calculateFinancials(budget)
            }
        }

        viewModel.allCustomMenus.observe(viewLifecycleOwner) { customList ->
            customMenuItems = customList.map { it.toMenuItem() }
            applyFilter()
        }
    }

    private fun logMenuExpense(menu: MenuItem) {
        val tx = Transaction(
            amount = menu.price,
            category = "makan",
            description = menu.name,
            isExpense = true
        )
        val budget = viewModel.latestBudget.value
        val totalSpendable = (viewModel.sisaUang.value ?: 0.0) + (viewModel.remainingToday.value ?: 0.0)
        val brankasAvailable = budget?.brankasAmount ?: 0.0

        if (budget != null && menu.price > totalSpendable && brankasAvailable > 0.0) {
            BrankasEmergencyDialog.showShortfallPrompt(
                context = requireContext(),
                expenseDesc = menu.name,
                expenseAmount = menu.price,
                totalSpendable = totalSpendable,
                availableBrankas = brankasAvailable,
                onCoverFromBrankas = { coverAmount ->
                    viewModel.addTransactionWithBrankasCover(tx, coverAmount)
                    Toast.makeText(
                        requireContext(),
                        "${menu.name} dicatat memakai ${CurrencyFormatter.format(coverAmount)} dari Brankas!",
                        Toast.LENGTH_LONG
                    ).show()
                },
                onOpenCustomDisburse = { suggested ->
                    BrankasEmergencyDialog.showDisburseDialog(
                        context = requireContext(),
                        availableBrankas = brankasAvailable,
                        isBrankasLocked = budget.isBrankasLocked,
                        suggestedAmount = maxOf(suggested, menu.price)
                    ) { amount, mode ->
                        viewModel.useBrankasForSpending(amount, mode) { actual ->
                            if (!isAdded) return@useBrankasForSpending
                            val dest = if (mode == BudgetCalculator.BrankasDisbursementMode.FOR_TODAY) {
                                "jatah hari ini"
                            } else {
                                "sisa hari siklus"
                            }
                            Toast.makeText(
                                requireContext(),
                                "${CurrencyFormatter.format(actual)} dicairkan ke $dest",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                },
                onRecordAnyway = {
                    viewModel.addTransaction(tx)
                    Toast.makeText(
                        requireContext(),
                        "${menu.name} (${CurrencyFormatter.format(menu.price)}) dicatat!",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
            return
        }

        viewModel.addTransaction(tx)
        Toast.makeText(
            requireContext(),
            "${menu.name} (${CurrencyFormatter.format(menu.price)}) dicatat!",
            Toast.LENGTH_SHORT
        ).show()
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
