package com.bumbuhabang.kossaku.ui.menu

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
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.model.CustomMenuItem
import com.bumbuhabang.kossaku.data.model.MenuItem
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.databinding.FragmentMenuBinding
import com.bumbuhabang.kossaku.ui.dashboard.DashboardViewModel
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.bumbuhabang.kossaku.util.MenuDataProvider
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial

class MenuFragment : Fragment() {

    private var _binding: FragmentMenuBinding? = null
    private val binding get() = _binding!!
    private val viewModel: DashboardViewModel by activityViewModels()
    private lateinit var menuAdapter: MenuAdapter
    private var currentBudget: Double = 0.0
    private var selectedCategory: String = "semua"
    private var searchQuery: String = ""
    private var customMenuItems: List<MenuItem> = emptyList()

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
        setupRecyclerView()
        setupTabs()
        setupListeners()
        observeData()
    }

    private fun setupRecyclerView() {
        menuAdapter = MenuAdapter(
            onLogMenu = { menu -> logMenuExpense(menu) },
            onDeleteCustomMenu = { menu -> confirmDeleteCustomMenu(menu) }
        )
        binding.rvMenuItems.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = menuAdapter
        }
    }

    private fun setupTabs() {
        binding.chipGroupMenuCategory.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedCategory = when (checkedIds.firstOrNull()) {
                R.id.chipMenuTanggalTua -> "tanggal_tua"
                R.id.chipMenuSarapan -> "sarapan"
                R.id.chipMenuSiang -> "makan_siang"
                R.id.chipMenuMalam -> "makan_malam"
                R.id.chipMenuSnack -> "snack"
                else -> "semua"
            }
            applyFilter()
        }
    }

    private fun setupListeners() {
        binding.switchAffordableOnly.setOnCheckedChangeListener { _, _ ->
            applyFilter()
        }

        binding.etSearchMenu.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString()?.trim().orEmpty()
                applyFilter()
            }
        })

        binding.btnToggleMenuSearch.setOnClickListener {
            val isShown = binding.layoutMenuSearchBox.visibility == View.VISIBLE
            binding.layoutMenuSearchBox.visibility = if (isShown) View.GONE else View.VISIBLE
            if (!isShown) {
                binding.etSearchMenu.requestFocus()
            } else {
                binding.etSearchMenu.setText("")
            }
        }

        binding.btnAddCustomMenu.setOnClickListener {
            showAddCustomMenuDialog()
        }
    }

    private fun showAddCustomMenuDialog() {
        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_add_custom_menu, null)

        val etName = dialogView.findViewById<EditText>(R.id.etCustomMenuName)
        val etPrice = dialogView.findViewById<EditText>(R.id.etCustomMenuPrice)
        val chipGroup = dialogView.findViewById<ChipGroup>(R.id.chipGroupCustomMenuCat)
        val switchHemat = dialogView.findViewById<SwitchMaterial>(R.id.switchCustomTanggalTua)

        CurrencyFormatter.attachThousandSeparator(etPrice)

        var chosenCategory = "makan_siang"
        chipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                chosenCategory = when (checkedIds[0]) {
                    R.id.chipCustomSarapan -> "sarapan"
                    R.id.chipCustomMalam -> "makan_malam"
                    R.id.chipCustomSnack -> "snack"
                    else -> "makan_siang"
                }
            }
        }

        MaterialAlertDialogBuilder(requireContext())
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
            .show()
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
        val menus = MenuDataProvider.filterMenus(
            category = selectedCategory,
            maxBudget = currentBudget,
            affordableOnly = affordableOnly,
            customMenus = customMenuItems,
            searchQuery = searchQuery
        )
        menuAdapter.submitList(menus)
        binding.tvEmptyMenu.visibility = if (menus.isEmpty()) View.VISIBLE else View.GONE
        binding.rvMenuItems.visibility = if (menus.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun observeData() {
        viewModel.jatahHarian.observe(viewLifecycleOwner) { dailyAllowance ->
            currentBudget = dailyAllowance
            binding.tvMenuBudget.text = CurrencyFormatter.format(dailyAllowance)
            binding.tvMenuModeBadge.visibility =
                if (viewModel.latestBudget.value != null && dailyAllowance < 20000.0) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
            applyFilter()
        }

        viewModel.latestBudget.observe(viewLifecycleOwner) { budget ->
            if (budget != null) {
                viewModel.calculateFinancials(budget)
            } else {
                currentBudget = 0.0
                binding.tvMenuBudget.text = "Belum diatur"
                binding.tvMenuModeBadge.visibility = View.GONE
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
        viewModel.addTransaction(
            Transaction(
                amount = menu.price,
                category = "makan",
                description = menu.name,
                isExpense = true
            )
        )
        Toast.makeText(
            requireContext(),
            "${menu.name} (${CurrencyFormatter.format(menu.price)}) dicatat!",
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
