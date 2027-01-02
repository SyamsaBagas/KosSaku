package com.bumbuhabang.kossaku.ui.menu

import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import coil.dispose
import coil.load
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.model.CustomMenuItem
import com.bumbuhabang.kossaku.data.model.MenuContentType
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
import com.bumbuhabang.kossaku.util.ImageStorageHelper
import com.bumbuhabang.kossaku.util.MenuDataProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputLayout
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MenuFragment : Fragment() {

    private var _binding: FragmentMenuBinding? = null
    private val binding get() = _binding!!
    private val viewModel: DashboardViewModel by activityViewModels()
    private val uiDraftViewModel: UiDraftViewModel by activityViewModels()
    private lateinit var menuAdapter: MenuAdapter

    private var currentBudget: Double = 0.0
    private var selectedCategory: String = "semua"
    private var selectedTabMode: String = MenuDataProvider.TAB_SEMUA
    private var selectedPriceFilter: String = MenuDataProvider.PRICE_ALL
    private var selectedContentTypeFilter: String = MenuDataProvider.TYPE_ALL
    private var searchQuery: String = ""
    private var customMenuItems: List<MenuItem> = emptyList()
    private var customMenuEntities: List<CustomMenuItem> = emptyList()

    private var activeDialog: android.app.Dialog? = null
    private var captureActiveDialogDraft: (() -> Unit)? = null
    private var isDismissingForConfigChange: Boolean = false

    private var pendingCameraFile: File? = null
    private var onImagePickedCallback: ((String) -> Unit)? = null

    private val pickMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                ImageStorageHelper.saveFromUri(appContext, uri)
            }
            if (!isAdded) return@launch
            if (savedPath != null) {
                onImagePickedCallback?.invoke(savedPath)
            } else {
                Toast.makeText(requireContext(), "Gagal memuat foto", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val tempFile = pendingCameraFile
        pendingCameraFile = null
        if (!success || tempFile == null) {
            tempFile?.delete()
            return@registerForActivityResult
        }
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                ImageStorageHelper.saveFromFile(appContext, tempFile)
            }
            if (!isAdded) return@launch
            if (savedPath != null) {
                onImagePickedCallback?.invoke(savedPath)
            } else {
                Toast.makeText(requireContext(), "Gagal menyimpan foto kamera", Toast.LENGTH_SHORT).show()
            }
        }
    }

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
        selectedTabMode = uiDraftViewModel.menuTabMode
        selectedPriceFilter = uiDraftViewModel.menuPriceFilter
        selectedContentTypeFilter = uiDraftViewModel.menuContentTypeFilter
        searchQuery = uiDraftViewModel.menuSearchQuery
        binding.switchAffordableOnly.isChecked = uiDraftViewModel.menuAffordableOnly

        setupRecyclerView()
        setupTabs()
        setupFilterPills()
        setupListeners()
        updateTabUI(animate = false)
        updateFilterPillUI(animate = false)

        // Spring physics press bounce on interactive controls
        UiMotion.attachPressBounce(
            binding.btnAddCustomMenu,
            binding.btnMenuSetupBudget,
            binding.btnResetMenuFilter,
            binding.btnFilterCategory,
            binding.btnFilterPrice,
            binding.btnFilterType,
            binding.btnFilterPanel
        )

        // Stagger entrance for filter pills & spring entrance for FAB
        UiMotion.animateStaggerViews(
            listOf(
                binding.btnFilterCategory,
                binding.btnFilterPrice,
                binding.btnFilterType,
                binding.btnFilterPanel
            ),
            baseDelayMs = 40L,
            stepDelayMs = 35L,
            offsetDp = 8f
        )
        UiMotion.springEntranceFromBottom(binding.btnAddCustomMenu, offsetDp = 26f, delayMs = 90L)

        observeData()

        view.post {
            val draft = uiDraftViewModel.activeAddCustomMenuDraft
            if (isAdded && _binding != null && activeDialog?.isShowing != true && draft != null) {
                showAddCustomMenuSheet(draft)
            }
        }
    }

    private fun setupRecyclerView() {
        menuAdapter = MenuAdapter(
            onOpenMenuDetail = { menu, photoView -> showMenuDetailSheet(menu, photoView) },
            onLogMenu = { menu -> logMenuExpense(menu) },
            onEditCustomMenu = { menu -> openEditCustomMenu(menu) },
            onDeleteCustomMenu = { menu, cardView -> confirmDeleteCustomMenu(menu, cardView) }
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
        binding.tabMenuSemua.setOnClickListener { selectTabMode(MenuDataProvider.TAB_SEMUA) }
        binding.tabMenuTermurah.setOnClickListener { selectTabMode(MenuDataProvider.TAB_TERMURAH) }
        binding.tabMenuTanggalTua.setOnClickListener { selectTabMode(MenuDataProvider.TAB_TANGGAL_TUA) }
        binding.tabMenuSaya.setOnClickListener { selectTabMode(MenuDataProvider.TAB_MENU_SAYA) }
    }

    private fun selectTabMode(mode: String) {
        if (selectedTabMode == mode) return
        selectedTabMode = mode
        uiDraftViewModel.menuTabMode = mode
        updateTabUI(animate = true)
        applyFilter(triggerLayoutAnim = true)
    }

    private fun updateTabUI(animate: Boolean) {
        val activeColor = ContextCompat.getColor(requireContext(), R.color.ks_menu_tab_active)
        val inactiveColor = ContextCompat.getColor(requireContext(), R.color.text_secondary)

        val tabs = listOf(
            Triple(MenuDataProvider.TAB_SEMUA, binding.tvTabSemua, binding.indicatorTabSemua),
            Triple(MenuDataProvider.TAB_TERMURAH, binding.tvTabTermurah, binding.indicatorTabTermurah),
            Triple(MenuDataProvider.TAB_TANGGAL_TUA, binding.tvTabTanggalTua, binding.indicatorTabTanggalTua),
            Triple(MenuDataProvider.TAB_MENU_SAYA, binding.tvTabMenuSaya, binding.indicatorTabMenuSaya)
        )
        tabs.forEach { (mode, labelView, indicatorView) ->
            val isActive = selectedTabMode == mode
            labelView.setTextColor(if (isActive) activeColor else inactiveColor)
            labelView.setTypeface(labelView.typeface, if (isActive) Typeface.BOLD else Typeface.NORMAL)
            indicatorView.visibility = if (isActive) View.VISIBLE else View.INVISIBLE
            if (isActive && animate) {
                UiMotion.popIcon(labelView)
            }
        }
    }

    private fun setupFilterPills() {
        binding.btnFilterCategory.setOnClickListener {
            val categories = listOf("semua", "sarapan", "makan_siang", "makan_malam", "snack")
            val labels = categories.map { MenuDataProvider.getCategoryLabel(it) }.toTypedArray()
            val currentIdx = categories.indexOf(selectedCategory).coerceAtLeast(0)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Pilih Kategori Menu")
                .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                    selectedCategory = categories[which]
                    uiDraftViewModel.menuSelectedCategory = selectedCategory
                    updateFilterPillUI(animate = true)
                    UiMotion.popIcon(binding.btnFilterCategory)
                    applyFilter(triggerLayoutAnim = true)
                    dialog.dismiss()
                }
                .setNegativeButton(R.string.batal, null)
                .show()
        }

        binding.btnFilterPrice.setOnClickListener {
            val options = listOf(
                MenuDataProvider.PRICE_ALL to "Semua Harga",
                MenuDataProvider.PRICE_UNDER_5K to "Maksimal Rp 5.000",
                MenuDataProvider.PRICE_UNDER_10K to "Maksimal Rp 10.000",
                MenuDataProvider.PRICE_UNDER_15K to "Maksimal Rp 15.000"
            )
            val labels = options.map { it.second }.toTypedArray()
            val currentIdx = options.indexOfFirst { it.first == selectedPriceFilter }.coerceAtLeast(0)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Rentang Harga")
                .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                    selectedPriceFilter = options[which].first
                    uiDraftViewModel.menuPriceFilter = selectedPriceFilter
                    updateFilterPillUI(animate = true)
                    UiMotion.popIcon(binding.btnFilterPrice)
                    applyFilter(triggerLayoutAnim = true)
                    dialog.dismiss()
                }
                .setNegativeButton(R.string.batal, null)
                .show()
        }

        binding.btnFilterType.setOnClickListener {
            val options = listOf(
                MenuDataProvider.TYPE_ALL to "Semua Tipe",
                MenuDataProvider.TYPE_RESEP to "Ada Resep Masak",
                MenuDataProvider.TYPE_REKOMENDASI to "Rekomendasi Beli"
            )
            val labels = options.map { it.second }.toTypedArray()
            val currentIdx = options.indexOfFirst { it.first == selectedContentTypeFilter }.coerceAtLeast(0)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Tipe Menu")
                .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                    selectedContentTypeFilter = options[which].first
                    uiDraftViewModel.menuContentTypeFilter = selectedContentTypeFilter
                    updateFilterPillUI(animate = true)
                    UiMotion.popIcon(binding.btnFilterType)
                    applyFilter(triggerLayoutAnim = true)
                    dialog.dismiss()
                }
                .setNegativeButton(R.string.batal, null)
                .show()
        }

        binding.btnFilterPanel.setOnClickListener {
            showQuickFilterDialog()
        }
    }

    private fun showQuickFilterDialog() {
        val hasBudget = viewModel.latestBudget.value != null
        val activeSummary = buildString {
            append("Kategori: ${MenuDataProvider.getCategoryLabel(selectedCategory)}\n")
            append("Harga: ${if (selectedPriceFilter == MenuDataProvider.PRICE_ALL) "Semua" else MenuDataProvider.getPriceFilterLabel(selectedPriceFilter)}\n")
            append("Tipe: ${if (selectedContentTypeFilter == MenuDataProvider.TYPE_ALL) "Semua" else MenuDataProvider.getContentTypeFilterLabel(selectedContentTypeFilter)}\n")
            if (hasBudget) {
                append("Sesuai jatah hari ini: ${if (binding.switchAffordableOnly.isChecked) "Aktif" else "Nonaktif"}")
            }
        }
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Filter Menu")
            .setMessage(activeSummary)
            .setPositiveButton("Tutup", null)
            .setNeutralButton("Reset Semua") { _, _ ->
                resetAllFilters()
            }
        if (hasBudget) {
            val toggleText = if (binding.switchAffordableOnly.isChecked) {
                "Matikan Sesuai Jatah"
            } else {
                "Aktifkan Sesuai Jatah"
            }
            builder.setNegativeButton(toggleText) { _, _ ->
                binding.switchAffordableOnly.isChecked = !binding.switchAffordableOnly.isChecked
            }
        }
        builder.show()
    }

    private fun updateFilterPillUI(animate: Boolean) {
        if (animate) {
            UiMotion.beginMorphTransition(binding.layoutMenuFilterBar, durationMs = 200L)
        }
        val ctx = requireContext()
        val normalText = ContextCompat.getColor(ctx, R.color.on_surface)
        val activeText = ContextCompat.getColor(ctx, R.color.ks_menu_tag_green)

        val isCatActive = selectedCategory != "semua"
        binding.tvFilterCategory.text = if (isCatActive) {
            MenuDataProvider.getCategoryLabel(selectedCategory)
        } else {
            "Kategori"
        }
        binding.tvFilterCategory.setTextColor(if (isCatActive) activeText else normalText)
        binding.btnFilterCategory.setBackgroundResource(
            if (isCatActive) R.drawable.bg_menu_filter_pill_active else R.drawable.bg_menu_filter_pill
        )

        val isPriceActive = selectedPriceFilter != MenuDataProvider.PRICE_ALL
        binding.tvFilterPrice.text = MenuDataProvider.getPriceFilterLabel(selectedPriceFilter)
        binding.tvFilterPrice.setTextColor(if (isPriceActive) activeText else normalText)
        binding.btnFilterPrice.setBackgroundResource(
            if (isPriceActive) R.drawable.bg_menu_filter_pill_active else R.drawable.bg_menu_filter_pill
        )

        val isTypeActive = selectedContentTypeFilter != MenuDataProvider.TYPE_ALL
        binding.tvFilterType.text = MenuDataProvider.getContentTypeFilterLabel(selectedContentTypeFilter)
        binding.tvFilterType.setTextColor(if (isTypeActive) activeText else normalText)
        binding.btnFilterType.setBackgroundResource(
            if (isTypeActive) R.drawable.bg_menu_filter_pill_active else R.drawable.bg_menu_filter_pill
        )

        val activeCount = listOf(
            isCatActive,
            isPriceActive,
            isTypeActive,
            binding.switchAffordableOnly.isChecked
        ).count { it }
        binding.tvFilterPanelLabel.text = if (activeCount > 0) "Filter ($activeCount)" else "Filter"
        val filterTint = if (activeCount > 0) activeText else normalText
        binding.tvFilterPanelLabel.setTextColor(filterTint)
        binding.ivFilterIcon.setColorFilter(filterTint)
    }

    private fun setupListeners() {
        // Morph Extended FAB (expand <-> shrink circular +) while scrolling feed
        binding.scrollMenuFeed.setOnScrollChangeListener(
            NestedScrollView.OnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                val dy = scrollY - oldScrollY
                if (dy > 14 && scrollY > 40) {
                    UiMotion.morphExtendedFab(binding.btnAddCustomMenu, expanded = false)
                } else if (dy < -10 || scrollY <= 24) {
                    UiMotion.morphExtendedFab(binding.btnAddCustomMenu, expanded = true)
                }
            }
        )

        binding.switchAffordableOnly.setOnCheckedChangeListener { _, isChecked ->
            uiDraftViewModel.menuAffordableOnly = isChecked
            updateFilterPillUI(animate = true)
            applyFilter(triggerLayoutAnim = true)
        }

        binding.etSearchMenu.setText(searchQuery)
        binding.btnClearMenuSearch.visibility = if (searchQuery.isNotBlank()) View.VISIBLE else View.GONE
        binding.etSearchMenu.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString()?.trim().orEmpty()
                uiDraftViewModel.menuSearchQuery = searchQuery
                UiMotion.setVisibilityAnimated(binding.btnClearMenuSearch, searchQuery.isNotBlank())
                applyFilter(triggerLayoutAnim = false)
            }
        })

        binding.btnClearMenuSearch.setOnClickListener {
            binding.etSearchMenu.setText("")
        }

        binding.btnAddCustomMenu.setOnClickListener {
            showAddCustomMenuSheet()
        }

        binding.btnMenuSetupBudget.setOnClickListener {
            uiDraftViewModel.pendingOpenSetupBudget = true
            PageTransitionNavigator.navigateToTab(findNavController(), R.id.nav_dashboard)
        }

        binding.btnResetMenuFilter.setOnClickListener {
            resetAllFilters()
        }
    }

    private fun resetAllFilters() {
        selectedCategory = "semua"
        selectedPriceFilter = MenuDataProvider.PRICE_ALL
        selectedContentTypeFilter = MenuDataProvider.TYPE_ALL
        selectedTabMode = MenuDataProvider.TAB_SEMUA
        uiDraftViewModel.menuSelectedCategory = selectedCategory
        uiDraftViewModel.menuPriceFilter = selectedPriceFilter
        uiDraftViewModel.menuContentTypeFilter = selectedContentTypeFilter
        uiDraftViewModel.menuTabMode = selectedTabMode
        binding.etSearchMenu.setText("")
        binding.switchAffordableOnly.isChecked = false
        updateTabUI(animate = true)
        updateFilterPillUI(animate = true)
        applyFilter(triggerLayoutAnim = true)
    }

    private fun showMenuDetailSheet(initialMenu: MenuItem, sharedSourcePhoto: View? = null) {
        val sharedBounds = UiMotion.captureSharedBounds(sharedSourcePhoto, cornerRadiusDp = 12f)
        val sheet = BottomSheetDialog(requireContext(), R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        val view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_menu_detail, null)
        sheet.setContentView(view)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        fun bindMenuToSheet(menu: MenuItem, isInitialOpen: Boolean) {
            val ctx = requireContext()
            val contentRoot = view.findViewById<LinearLayout>(R.id.layoutDetailContentRoot)
            val cardHeroPhoto = view.findViewById<View>(R.id.cardDetailHeroPhoto)
            val ivPhoto = view.findViewById<ImageView>(R.id.ivDetailMenuPhoto)
            val tvRibbon = view.findViewById<TextView>(R.id.tvDetailRibbon)
            val tvCategoryPill = view.findViewById<TextView>(R.id.tvDetailCategoryPill)
            val tvPrice = view.findViewById<TextView>(R.id.tvDetailPrice)
            val tvName = view.findViewById<TextView>(R.id.tvDetailMenuName)
            val tvMeta = view.findViewById<TextView>(R.id.tvDetailMeta)
            val tvBudgetStatus = view.findViewById<TextView>(R.id.tvDetailBudgetStatus)
            val layoutBudgetBanner = view.findViewById<LinearLayout>(R.id.layoutDetailBudgetBanner)

            val layoutTabs = view.findViewById<LinearLayout>(R.id.layoutDetailSectionTabs)
            val btnTabRecipe = view.findViewById<TextView>(R.id.btnDetailTabRecipe)
            val btnTabRec = view.findViewById<TextView>(R.id.btnDetailTabRecommendation)
            val layoutRecipeSection = view.findViewById<LinearLayout>(R.id.layoutDetailRecipeSection)
            val layoutRecSection = view.findViewById<LinearLayout>(R.id.layoutDetailRecommendationSection)
            val cardIngredients = view.findViewById<LinearLayout>(R.id.cardDetailIngredients)
            val cardSteps = view.findViewById<LinearLayout>(R.id.cardDetailSteps)
            val tvIngredients = view.findViewById<TextView>(R.id.tvDetailIngredients)
            val tvSteps = view.findViewById<TextView>(R.id.tvDetailSteps)
            val tvRecommendation = view.findViewById<TextView>(R.id.tvDetailRecommendation)
            val tvRelatedTitle = view.findViewById<TextView>(R.id.tvRelatedTitle)

            val btnEdit = view.findViewById<ImageButton>(R.id.btnDetailEditMenu)
            val btnDelete = view.findViewById<ImageButton>(R.id.btnDetailDeleteMenu)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseMenuDetail)
            val btnLogExpense = view.findViewById<MaterialButton>(R.id.btnDetailLogExpense)
            val relatedContainer = view.findViewById<LinearLayout>(R.id.layoutRelatedMenusContainer)

            UiMotion.attachPressBounce(btnLogExpense, btnTabRecipe, btnTabRec, pressedScale = 0.96f)

            if (!isInitialOpen) {
                UiMotion.beginMorphTransition(contentRoot, durationMs = 240L)
                UiMotion.popIcon(cardHeroPhoto)
            }

            // Photo
            if (menu.imageUrl.isNotBlank()) {
                val src: Any = if (menu.imageUrl.startsWith("http", ignoreCase = true)) {
                    menu.imageUrl
                } else {
                    File(menu.imageUrl)
                }
                ivPhoto.load(src) {
                    crossfade(200)
                }
            } else {
                ivPhoto.dispose()
                ivPhoto.setImageDrawable(null)
            }

            // Badge (Menu Kamu / Hemat)
            when {
                menu.customId != null -> {
                    tvRibbon.visibility = View.VISIBLE
                    tvRibbon.text = "Menu Kamu"
                    tvRibbon.setBackgroundResource(R.drawable.bg_menu_ribbon_green)
                    tvRibbon.setTextColor(ContextCompat.getColor(ctx, R.color.ks_menu_ribbon_custom_text))
                }
                menu.isTanggalTua -> {
                    tvRibbon.visibility = View.VISIBLE
                    tvRibbon.text = "Hemat"
                    tvRibbon.setBackgroundResource(R.drawable.bg_menu_ribbon_hemat)
                    tvRibbon.setTextColor(ContextCompat.getColor(ctx, R.color.ks_menu_ribbon_hemat_text))
                }
                else -> {
                    tvRibbon.visibility = View.GONE
                }
            }

            val catLabel = MenuDataProvider.getCategoryLabel(menu.category)
            tvCategoryPill.text = catLabel
            tvPrice.text = CurrencyFormatter.format(menu.price)
            tvName.text = menu.name
            tvMeta.text = buildString {
                append(catLabel)
                if (menu.customId != null) append(" · Custom")
                append(" · ${MenuContentType.label(menu.contentType)}")
            }

            // Budget Fit Banner
            val hasBudget = viewModel.latestBudget.value != null
            if (hasBudget) {
                layoutBudgetBanner.visibility = View.VISIBLE
                if (menu.price <= currentBudget) {
                    val leftAfter = (currentBudget - menu.price).coerceAtLeast(0.0)
                    tvBudgetStatus.text = "Muat jatah hari ini · Sisa ${CurrencyFormatter.format(leftAfter)} setelah dicatat"
                    tvBudgetStatus.setTextColor(ContextCompat.getColor(ctx, R.color.ks_menu_tag_green))
                    layoutBudgetBanner.setBackgroundResource(R.drawable.bg_menu_filter_pill_active)
                } else {
                    val over = menu.price - currentBudget
                    tvBudgetStatus.text = "Lewat jatah hari ini sebesar ${CurrencyFormatter.format(over)}"
                    tvBudgetStatus.setTextColor(ContextCompat.getColor(ctx, R.color.ks_menu_tag_danger))
                    layoutBudgetBanner.setBackgroundResource(R.drawable.bg_warning_banner)
                }
            } else {
                layoutBudgetBanner.visibility = View.GONE
            }

            // Populate Recipe & Recommendation Content
            val hasRecipe = menu.hasRecipe
            val hasRec = menu.hasRecommendation

            if (menu.ingredients.isNotBlank()) {
                cardIngredients.visibility = View.VISIBLE
                tvIngredients.text = formatBulletList(menu.ingredients)
            } else {
                cardIngredients.visibility = View.GONE
            }

            if (menu.recipeSteps.isNotBlank()) {
                cardSteps.visibility = View.VISIBLE
                tvSteps.text = formatNumberedSteps(menu.recipeSteps)
            } else {
                cardSteps.visibility = View.GONE
            }

            tvRecommendation.text = menu.recommendationNote.ifBlank {
                "Menu simpananmu dengan estimasi ${CurrencyFormatter.format(menu.price)}. Ketuk ikon edit di atas jika ingin menambahkan resep atau catatan warung."
            }

            fun selectDetailTab(showRecipe: Boolean, morph: Boolean) {
                if (morph) {
                    UiMotion.beginMorphTransition(contentRoot, durationMs = 220L)
                }
                layoutRecipeSection.visibility = if (showRecipe) View.VISIBLE else View.GONE
                layoutRecSection.visibility = if (showRecipe) View.GONE else View.VISIBLE
                if (showRecipe) {
                    btnTabRecipe.setBackgroundResource(R.drawable.bg_round_button)
                    btnTabRecipe.setTextColor(ContextCompat.getColor(ctx, R.color.white))
                    btnTabRecipe.setTypeface(btnTabRecipe.typeface, Typeface.BOLD)
                    btnTabRec.background = null
                    btnTabRec.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                    btnTabRec.setTypeface(btnTabRec.typeface, Typeface.NORMAL)
                    if (morph) UiMotion.popIcon(btnTabRecipe)
                } else {
                    btnTabRec.setBackgroundResource(R.drawable.bg_round_button)
                    btnTabRec.setTextColor(ContextCompat.getColor(ctx, R.color.white))
                    btnTabRec.setTypeface(btnTabRec.typeface, Typeface.BOLD)
                    btnTabRecipe.background = null
                    btnTabRecipe.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                    btnTabRecipe.setTypeface(btnTabRecipe.typeface, Typeface.NORMAL)
                    if (morph) UiMotion.popIcon(btnTabRec)
                }
            }

            if (hasRecipe && hasRec) {
                layoutTabs.visibility = View.VISIBLE
                val defaultToRecipe = menu.contentType != MenuContentType.REKOMENDASI
                selectDetailTab(defaultToRecipe, morph = false)
                btnTabRecipe.setOnClickListener { selectDetailTab(true, morph = true) }
                btnTabRec.setOnClickListener { selectDetailTab(false, morph = true) }
            } else if (hasRecipe) {
                layoutTabs.visibility = View.GONE
                layoutRecipeSection.visibility = View.VISIBLE
                layoutRecSection.visibility = View.GONE
            } else {
                layoutTabs.visibility = View.GONE
                layoutRecipeSection.visibility = View.GONE
                layoutRecSection.visibility = View.VISIBLE
            }

            // Custom menu Edit & Delete actions
            if (menu.customId != null) {
                btnEdit.visibility = View.VISIBLE
                btnDelete.visibility = View.VISIBLE
                btnEdit.setOnClickListener {
                    UiMotion.dismissDialogWithExit(sheet, view) {
                        openEditCustomMenu(menu)
                    }
                }
                btnDelete.setOnClickListener {
                    UiMotion.dismissDialogWithExit(sheet, view) {
                        confirmDeleteCustomMenu(menu, null)
                    }
                }
            } else {
                btnEdit.visibility = View.GONE
                btnDelete.visibility = View.GONE
            }

            btnClose.setOnClickListener {
                UiMotion.dismissDialogWithExit(sheet, view)
            }

            // Related Menu Recommendations with horizontal stagger
            relatedContainer.removeAllViews()
            val relatedMenus = MenuDataProvider.getRelatedMenus(
                current = menu,
                customMenus = customMenuItems,
                maxBudget = currentBudget,
                hasBudgetConfigured = hasBudget,
                limit = 5
            )
            val inflater = LayoutInflater.from(ctx)
            val relatedViews = mutableListOf<View>()
            relatedMenus.forEach { related ->
                val itemView = inflater.inflate(R.layout.item_related_menu, relatedContainer, false)
                val ivRel = itemView.findViewById<ImageView>(R.id.ivRelatedPhoto)
                val tvRelName = itemView.findViewById<TextView>(R.id.tvRelatedName)
                val tvRelPrice = itemView.findViewById<TextView>(R.id.tvRelatedPrice)

                tvRelName.text = related.name
                tvRelPrice.text = CurrencyFormatter.format(related.price)
                if (related.imageUrl.isNotBlank()) {
                    val src: Any = if (related.imageUrl.startsWith("http", ignoreCase = true)) {
                        related.imageUrl
                    } else {
                        File(related.imageUrl)
                    }
                    ivRel.load(src) {
                        crossfade(180)
                        size(240, 240)
                    }
                } else {
                    ivRel.dispose()
                    ivRel.setImageDrawable(null)
                }

                UiMotion.attachPressBounce(itemView, pressedScale = 0.95f)
                itemView.setOnClickListener {
                    bindMenuToSheet(related, isInitialOpen = false)
                    view.scrollTo(0, 0)
                }
                relatedContainer.addView(itemView)
                relatedViews.add(itemView)
            }

            btnLogExpense.text = "+ Catat ke Pengeluaran · ${CurrencyFormatter.format(menu.price)}"
            btnLogExpense.setOnClickListener {
                UiMotion.dismissDialogWithExit(sheet, view) {
                    logMenuExpense(menu)
                }
            }

            // Choreographed Stagger on initial open
            if (isInitialOpen) {
                val activeSection = if (layoutRecipeSection.visibility == View.VISIBLE) {
                    layoutRecipeSection
                } else {
                    layoutRecSection
                }
                UiMotion.animateStaggerViews(
                    listOf(tvName, tvMeta, layoutBudgetBanner, layoutTabs, activeSection, tvRelatedTitle, btnLogExpense),
                    baseDelayMs = 70L,
                    stepDelayMs = 38L,
                    offsetDp = 12f
                )
                UiMotion.animateHorizontalStagger(relatedViews, baseDelayMs = 150L, stepDelayMs = 42L)
            }
        }

        bindMenuToSheet(initialMenu, isInitialOpen = true)
        activeDialog = sheet
        sheet.setOnDismissListener {
            if (activeDialog === sheet) {
                activeDialog = null
            }
        }
        sheet.show()

        // Launch Shared Element photo morph from card thumbnail -> hero photo card
        val heroCard = view.findViewById<View>(R.id.cardDetailHeroPhoto)
        UiMotion.runSharedElementPhotoEnter(
            dialog = sheet,
            sourceBounds = sharedBounds,
            targetPhotoContainer = heroCard,
            imageSource = initialMenu.imageUrl,
            targetCornerRadiusDp = 16f
        )
    }

    private fun formatBulletList(raw: String): String {
        return raw.lines()
            .map { it.trim().removePrefix("•").removePrefix("-").trim() }
            .filter { it.isNotBlank() }
            .joinToString("\n") { "• $it" }
    }

    private fun formatNumberedSteps(raw: String): String {
        val cleaned = raw.lines()
            .map { line ->
                line.trim().replace(Regex("^\\d+[.)]\\s*"), "")
            }
            .filter { it.isNotBlank() }
        return cleaned.mapIndexed { idx, step -> "${idx + 1}. $step" }
            .joinToString("\n")
    }

    private fun openEditCustomMenu(menu: MenuItem) {
        val id = menu.customId ?: return
        val entity = customMenuEntities.firstOrNull { it.id == id }
        val draft = UiDraftViewModel.AddCustomMenuDraft(
            editingMenuId = id,
            nameText = entity?.name ?: menu.name,
            priceText = CurrencyFormatter.formatPlainNumber(entity?.price ?: menu.price),
            category = entity?.category ?: menu.category,
            contentType = entity?.contentType ?: menu.contentType,
            ingredientsText = entity?.ingredients ?: menu.ingredients,
            recipeStepsText = entity?.recipeSteps ?: menu.recipeSteps,
            recommendationNoteText = entity?.recommendationNote ?: menu.recommendationNote,
            imagePath = entity?.imageUrl ?: menu.imageUrl,
            originalImagePath = entity?.imageUrl ?: menu.imageUrl,
            isTanggalTua = entity?.isTanggalTua ?: menu.isTanggalTua
        )
        showAddCustomMenuSheet(draft)
    }

    private fun showAddCustomMenuSheet(
        restoringDraft: UiDraftViewModel.AddCustomMenuDraft? = null
    ) {
        val sheet = BottomSheetDialog(requireContext(), R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_add_custom_menu, null)
        sheet.setContentView(dialogView)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val formRoot = dialogView.findViewById<LinearLayout>(R.id.layoutAddMenuFormRoot)
        val tvTitle = dialogView.findViewById<TextView>(R.id.tvCustomMenuDialogTitle)
        val btnClose = dialogView.findViewById<ImageButton>(R.id.btnCloseAddMenu)
        val ivPhotoPreview = dialogView.findViewById<ImageView>(R.id.ivCustomMenuPhotoPreview)
        val btnCamera = dialogView.findViewById<MaterialButton>(R.id.btnCustomMenuCamera)
        val btnGallery = dialogView.findViewById<MaterialButton>(R.id.btnCustomMenuGallery)
        val btnRemovePhoto = dialogView.findViewById<ImageButton>(R.id.btnCustomMenuRemovePhoto)

        val etName = dialogView.findViewById<EditText>(R.id.etCustomMenuName)
        val etPrice = dialogView.findViewById<EditText>(R.id.etCustomMenuPrice)
        val chipGroupCat = dialogView.findViewById<ChipGroup>(R.id.chipGroupCustomMenuCat)
        val chipGroupType = dialogView.findViewById<ChipGroup>(R.id.chipGroupCustomContentType)

        val layoutRecipeInputs = dialogView.findViewById<LinearLayout>(R.id.layoutCustomRecipeInputs)
        val etIngredients = dialogView.findViewById<EditText>(R.id.etCustomIngredients)
        val etSteps = dialogView.findViewById<EditText>(R.id.etCustomRecipeSteps)
        val tilRecommendation = dialogView.findViewById<TextInputLayout>(R.id.tilCustomRecommendation)
        val etRecommendation = dialogView.findViewById<EditText>(R.id.etCustomRecommendation)
        val switchHemat = dialogView.findViewById<SwitchMaterial>(R.id.switchCustomTanggalTua)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancelCustomMenu)
        val btnSave = dialogView.findViewById<MaterialButton>(R.id.btnSaveCustomMenu)

        UiMotion.attachPressBounce(btnCamera, btnGallery, btnCancel, btnSave, pressedScale = 0.95f)

        val draft = restoringDraft ?: UiDraftViewModel.AddCustomMenuDraft()
        uiDraftViewModel.activeAddCustomMenuDraft = draft

        val isEditing = draft.editingMenuId != null
        tvTitle.text = if (isEditing) "Edit Menu Kamu" else "Tambah Menu Sendiri"
        btnSave.text = if (isEditing) "Simpan Perubahan" else "Simpan Menu"

        var chosenCategory = draft.category
        var chosenContentType = draft.contentType
        var attachedImagePath = draft.imagePath
        var savedSuccessfully = false

        fun updatePhotoPreview(path: String, animate: Boolean) {
            if (animate) {
                UiMotion.beginMorphTransition(formRoot, durationMs = 200L)
            }
            attachedImagePath = path
            draft.imagePath = path
            if (path.isNotBlank()) {
                val src: Any = if (path.startsWith("http", ignoreCase = true)) path else File(path)
                ivPhotoPreview.load(src) {
                    crossfade(180)
                    size(256, 256)
                }
                UiMotion.setVisibilityAnimated(btnRemovePhoto, true)
                if (animate) UiMotion.popIcon(ivPhotoPreview)
            } else {
                ivPhotoPreview.dispose()
                ivPhotoPreview.setImageDrawable(null)
                UiMotion.setVisibilityAnimated(btnRemovePhoto, false)
            }
        }

        fun updateContentTypeVisibility(type: String, animate: Boolean) {
            if (animate) {
                UiMotion.beginMorphTransition(formRoot, durationMs = 230L)
            }
            layoutRecipeInputs.visibility = if (type == MenuContentType.REKOMENDASI) View.GONE else View.VISIBLE
            tilRecommendation.visibility = if (type == MenuContentType.RESEP) View.GONE else View.VISIBLE
        }

        updatePhotoPreview(attachedImagePath, animate = false)
        etName.setText(draft.nameText)
        etName.setSelection(draft.nameText.length)
        if (draft.priceText.isNotEmpty()) {
            etPrice.setText(draft.priceText)
            etPrice.setSelection(draft.priceText.length)
        }
        etIngredients.setText(draft.ingredientsText)
        etSteps.setText(draft.recipeStepsText)
        etRecommendation.setText(draft.recommendationNoteText)

        chipGroupCat.check(
            when (chosenCategory) {
                "sarapan" -> R.id.chipCustomSarapan
                "makan_malam" -> R.id.chipCustomMalam
                "snack" -> R.id.chipCustomSnack
                else -> R.id.chipCustomSiang
            }
        )
        chipGroupType.check(
            when (chosenContentType) {
                MenuContentType.RESEP -> R.id.chipTypeResep
                MenuContentType.REKOMENDASI -> R.id.chipTypeRekomendasi
                else -> R.id.chipTypeKeduanya
            }
        )
        updateContentTypeVisibility(chosenContentType, animate = false)
        switchHemat.isChecked = draft.isTanggalTua

        CurrencyFormatter.attachThousandSeparator(etPrice) {
            draft.priceText = etPrice.text?.toString().orEmpty()
        }

        fun attachSimpleWatcher(editText: EditText, onChanged: (String) -> Unit) {
            editText.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    onChanged(s?.toString().orEmpty())
                }
            })
        }

        attachSimpleWatcher(etName) { draft.nameText = it }
        attachSimpleWatcher(etIngredients) { draft.ingredientsText = it }
        attachSimpleWatcher(etSteps) { draft.recipeStepsText = it }
        attachSimpleWatcher(etRecommendation) { draft.recommendationNoteText = it }

        chipGroupCat.setOnCheckedStateChangeListener { _, checkedIds ->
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

        chipGroupType.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                chosenContentType = when (checkedIds[0]) {
                    R.id.chipTypeResep -> MenuContentType.RESEP
                    R.id.chipTypeRekomendasi -> MenuContentType.REKOMENDASI
                    else -> MenuContentType.KEDUANYA
                }
                draft.contentType = chosenContentType
                updateContentTypeVisibility(chosenContentType, animate = true)
            }
        }

        switchHemat.setOnCheckedChangeListener { _, isChecked ->
            draft.isTanggalTua = isChecked
        }

        val handlePickedImage: (String) -> Unit = { newPath ->
            if (attachedImagePath.isNotBlank() &&
                attachedImagePath != draft.originalImagePath &&
                !attachedImagePath.startsWith("http", ignoreCase = true)
            ) {
                ImageStorageHelper.deleteImageIfExists(attachedImagePath)
            }
            updatePhotoPreview(newPath, animate = true)
        }

        btnGallery.setOnClickListener {
            onImagePickedCallback = handlePickedImage
            pickMediaLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }

        btnCamera.setOnClickListener {
            onImagePickedCallback = handlePickedImage
            launchCameraCapture()
        }

        btnRemovePhoto.setOnClickListener {
            if (attachedImagePath.isNotBlank() &&
                attachedImagePath != draft.originalImagePath &&
                !attachedImagePath.startsWith("http", ignoreCase = true)
            ) {
                ImageStorageHelper.deleteImageIfExists(attachedImagePath)
            }
            updatePhotoPreview("", animate = true)
        }

        btnClose.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, dialogView) }
        btnCancel.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, dialogView) }

        btnSave.setOnClickListener {
            val name = etName.text?.toString()?.trim().orEmpty()
            val price = CurrencyFormatter.parsePlainNumber(etPrice.text?.toString()) ?: 0.0
            if (name.isBlank() || price <= 0.0) {
                Toast.makeText(
                    requireContext(),
                    "Isi nama dan harga menu dengan benar",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            val ingredients = if (chosenContentType == MenuContentType.REKOMENDASI) {
                ""
            } else {
                etIngredients.text?.toString()?.trim().orEmpty()
            }
            val steps = if (chosenContentType == MenuContentType.REKOMENDASI) {
                ""
            } else {
                etSteps.text?.toString()?.trim().orEmpty()
            }
            val recommendation = if (chosenContentType == MenuContentType.RESEP) {
                ""
            } else {
                etRecommendation.text?.toString()?.trim().orEmpty()
            }

            val item = CustomMenuItem(
                id = draft.editingMenuId ?: 0L,
                name = name,
                price = price,
                category = chosenCategory,
                isTanggalTua = switchHemat.isChecked,
                imageUrl = attachedImagePath,
                contentType = chosenContentType,
                ingredients = ingredients,
                recipeSteps = steps,
                recommendationNote = recommendation
            )
            if (isEditing) {
                viewModel.updateCustomMenu(item)
                Toast.makeText(requireContext(), "Menu \"$name\" diperbarui", Toast.LENGTH_SHORT).show()
            } else {
                viewModel.addCustomMenu(item)
                Toast.makeText(requireContext(), "Menu \"$name\" ditambahkan", Toast.LENGTH_SHORT).show()
            }
            savedSuccessfully = true
            UiMotion.dismissDialogWithExit(sheet, dialogView)
        }

        captureActiveDialogDraft = {
            draft.nameText = etName.text?.toString().orEmpty()
            draft.priceText = etPrice.text?.toString().orEmpty()
            draft.category = chosenCategory
            draft.contentType = chosenContentType
            draft.ingredientsText = etIngredients.text?.toString().orEmpty()
            draft.recipeStepsText = etSteps.text?.toString().orEmpty()
            draft.recommendationNoteText = etRecommendation.text?.toString().orEmpty()
            draft.imagePath = attachedImagePath
            draft.isTanggalTua = switchHemat.isChecked
        }
        activeDialog = sheet

        sheet.setOnDismissListener {
            if (activeDialog === sheet) {
                activeDialog = null
                captureActiveDialogDraft = null
            }
            if (!isDismissingForConfigChange) {
                if (!savedSuccessfully &&
                    attachedImagePath.isNotBlank() &&
                    attachedImagePath != draft.originalImagePath &&
                    !attachedImagePath.startsWith("http", ignoreCase = true)
                ) {
                    ImageStorageHelper.deleteImageIfExists(attachedImagePath)
                }
                uiDraftViewModel.activeAddCustomMenuDraft = null
                onImagePickedCallback = null
            }
        }
        sheet.show()
    }

    private fun launchCameraCapture() {
        try {
            val tempFile = ImageStorageHelper.createTempCameraFile(requireContext())
            pendingCameraFile = tempFile
            val uri = ImageStorageHelper.getUriForFile(requireContext(), tempFile)
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            Toast.makeText(requireContext(), "Kamera tidak tersedia", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmDeleteCustomMenu(menu: MenuItem, sourceCardView: View? = null) {
        val id = menu.customId ?: return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Hapus Menu Custom")
            .setMessage("Hapus \"${menu.name}\" dari daftar menu?")
            .setPositiveButton(R.string.hapus) { _, _ ->
                // Play crisp item exit animation before removing from Room
                UiMotion.animateItemExit(sourceCardView) {
                    viewModel.deleteCustomMenu(id)
                    if (isAdded) {
                        Toast.makeText(requireContext(), "Menu dihapus", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(R.string.batal, null)
            .show()
    }

    private fun applyFilter(triggerLayoutAnim: Boolean = false) {
        val affordableOnly = binding.switchAffordableOnly.isChecked
        val hasBudget = viewModel.latestBudget.value != null
        menuAdapter.updateAllowanceContext(currentBudget, hasBudget)
        val menus = MenuDataProvider.filterMenus(
            category = selectedCategory,
            maxBudget = currentBudget,
            affordableOnly = affordableOnly,
            customMenus = customMenuItems,
            searchQuery = searchQuery,
            hasBudgetConfigured = hasBudget,
            tabMode = selectedTabMode,
            priceFilter = selectedPriceFilter,
            contentTypeFilter = selectedContentTypeFilter
        )
        menuAdapter.submitList(menus) {
            if (triggerLayoutAnim && isAdded && _binding != null && menus.isNotEmpty()) {
                UiMotion.runLayoutAnimation(binding.rvMenuItems, R.anim.layout_anim_menu_stagger)
            }
        }
        val isEmpty = menus.isEmpty()
        if (isEmpty) {
            binding.tvEmptyMenu.text = if (hasBudget && affordableOnly && currentBudget <= 0.0) {
                "Sisa jatah hari ini sudah habis (Rp 0).\nKetuk tombol di bawah untuk tetap melihat semua menu."
            } else if (selectedTabMode == MenuDataProvider.TAB_MENU_SAYA && customMenuItems.isEmpty()) {
                "Belum ada menu buatanmu sendiri.\nKetuk tombol Tambah menu di bawah untuk menambahkan resep atau rekomendasi favorit."
            } else {
                "Tidak ada menu yang sesuai filter saat ini.\nUbah pencarian atau matikan filter jatah harian."
            }
        }
        if (triggerLayoutAnim) {
            UiMotion.beginMorphTransition(binding.layoutMenuFeedRoot, durationMs = 200L)
        }
        binding.tvEmptyMenu.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.btnResetMenuFilter.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.rvMenuItems.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    private fun observeData() {
        viewModel.remainingToday.observe(viewLifecycleOwner) { remainingAllowance ->
            currentBudget = remainingAllowance
            if (viewModel.latestBudget.value != null) {
                // Rolling numbers vertical digit roll on RollingNumberTextView
                UiMotion.animateCurrencyText(binding.tvMenuBudget, remainingAllowance)
            } else {
                UiMotion.resetCurrencyTracking(binding.tvMenuBudget)
                binding.tvMenuBudget.snapText("Belum diatur")
            }
            UiMotion.setVisibilityAnimated(
                binding.tvMenuModeBadge,
                viewModel.latestBudget.value != null && remainingAllowance < 20000.0
            )
            applyFilter(triggerLayoutAnim = false)
        }

        viewModel.latestBudget.observe(viewLifecycleOwner) { budget ->
            if (budget != null) {
                binding.btnMenuSetupBudget.visibility = View.GONE
                viewModel.calculateFinancials(budget)
            } else {
                currentBudget = 0.0
                UiMotion.resetCurrencyTracking(binding.tvMenuBudget)
                binding.tvMenuBudget.snapText("Belum diatur")
                binding.tvMenuModeBadge.visibility = View.GONE
                binding.btnMenuSetupBudget.visibility = View.VISIBLE
                applyFilter(triggerLayoutAnim = false)
            }
        }

        viewModel.allTransactions.observe(viewLifecycleOwner) {
            viewModel.latestBudget.value?.let { budget ->
                viewModel.calculateFinancials(budget)
            }
        }

        viewModel.allCustomMenus.observe(viewLifecycleOwner) { customList ->
            customMenuEntities = customList
            customMenuItems = customList.map { it.toMenuItem() }
            applyFilter(triggerLayoutAnim = false)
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
