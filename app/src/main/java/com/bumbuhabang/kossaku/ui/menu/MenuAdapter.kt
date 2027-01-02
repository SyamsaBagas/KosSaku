package com.bumbuhabang.kossaku.ui.menu

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.model.MenuContentType
import com.bumbuhabang.kossaku.data.model.MenuItem
import com.bumbuhabang.kossaku.databinding.ItemMenuBinding
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.bumbuhabang.kossaku.util.MenuDataProvider
import java.io.File

class MenuAdapter(
    private val onOpenMenuDetail: (MenuItem, View) -> Unit,
    private val onLogMenu: (MenuItem) -> Unit,
    private val onEditCustomMenu: (MenuItem) -> Unit = {},
    private val onDeleteCustomMenu: (MenuItem, View) -> Unit = { _, _ -> }
) : ListAdapter<MenuItem, MenuAdapter.ViewHolder>(DiffCallback) {

    private var lastAnimatedPosition = -1
    private var remainingAllowance: Double = 0.0
    private var hasBudgetConfigured: Boolean = false

    fun updateAllowanceContext(remaining: Double, hasBudget: Boolean) {
        val changed = remainingAllowance != remaining || hasBudgetConfigured != hasBudget
        remainingAllowance = remaining
        hasBudgetConfigured = hasBudget
        if (changed && itemCount > 0) {
            notifyItemRangeChanged(0, itemCount)
        }
    }

    override fun submitList(list: List<MenuItem>?) {
        lastAnimatedPosition = -1
        super.submitList(list)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemMenuBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        UiMotion.attachPressBounce(binding.cardMenuRoot, pressedScale = 0.98f)
        UiMotion.attachPressBounce(
            binding.btnLogMenu,
            binding.btnEditCustomMenu,
            binding.btnDeleteCustomMenu,
            pressedScale = 0.92f
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
        if (position > lastAnimatedPosition && position < 8) {
            lastAnimatedPosition = position
            UiMotion.animateListItemEntrance(holder.itemView, position)
        }
    }

    inner class ViewHolder(
        private val binding: ItemMenuBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(menu: MenuItem) {
            val ctx = binding.root.context

            // Reset recycled view transforms in case previous item played an exit animation
            binding.cardMenuRoot.animate().cancel()
            binding.cardMenuRoot.alpha = 1f
            binding.cardMenuRoot.translationX = 0f
            binding.cardMenuRoot.translationY = 0f
            binding.cardMenuRoot.scaleX = 1f
            binding.cardMenuRoot.scaleY = 1f

            binding.tvMenuName.text = menu.name
            val catLabel = MenuDataProvider.getCategoryLabel(menu.category)
            binding.tvMenuCategory.text = buildString {
                append(catLabel)
                if (menu.customId != null) {
                    append(" · Custom")
                } else {
                    append(" · ${MenuContentType.label(menu.contentType)}")
                }
            }
            binding.tvMenuPrice.text = CurrencyFormatter.format(menu.price)
            binding.ivMenuPhoto.contentDescription = menu.name

            // Photo loading: supports both remote URLs and local file paths
            if (menu.imageUrl.isNotBlank()) {
                val source: Any = if (menu.imageUrl.startsWith("http", ignoreCase = true)) {
                    menu.imageUrl
                } else {
                    File(menu.imageUrl)
                }
                binding.ivMenuPhoto.load(source) {
                    crossfade(200)
                    size(320, 320)
                }
            } else {
                binding.ivMenuPhoto.dispose()
                binding.ivMenuPhoto.setImageDrawable(null)
            }

            // Single clean badge on photo (Menu Kamu / Hemat)
            when {
                menu.customId != null -> {
                    binding.tvPhotoRibbon.visibility = View.VISIBLE
                    binding.tvPhotoRibbon.text = "Menu Kamu"
                    binding.tvPhotoRibbon.setBackgroundResource(R.drawable.bg_menu_ribbon_green)
                    binding.tvPhotoRibbon.setTextColor(
                        ContextCompat.getColor(ctx, R.color.ks_menu_ribbon_custom_text)
                    )
                }
                menu.isTanggalTua -> {
                    binding.tvPhotoRibbon.visibility = View.VISIBLE
                    binding.tvPhotoRibbon.text = "Hemat"
                    binding.tvPhotoRibbon.setBackgroundResource(R.drawable.bg_menu_ribbon_hemat)
                    binding.tvPhotoRibbon.setTextColor(
                        ContextCompat.getColor(ctx, R.color.ks_menu_ribbon_hemat_text)
                    )
                }
                else -> {
                    binding.tvPhotoRibbon.visibility = View.GONE
                }
            }

            // Outlined Budget Fit Tag
            if (hasBudgetConfigured) {
                binding.tvMenuFitBadge.visibility = View.VISIBLE
                if (menu.price <= remainingAllowance) {
                    binding.tvMenuFitBadge.text = "Muat jatah"
                    binding.tvMenuFitBadge.setBackgroundResource(R.drawable.bg_menu_tag_outline_green)
                    binding.tvMenuFitBadge.setTextColor(
                        ContextCompat.getColor(ctx, R.color.ks_menu_tag_green)
                    )
                } else {
                    binding.tvMenuFitBadge.text = "Lewat jatah"
                    binding.tvMenuFitBadge.setBackgroundResource(R.drawable.bg_menu_tag_outline_danger)
                    binding.tvMenuFitBadge.setTextColor(
                        ContextCompat.getColor(ctx, R.color.ks_menu_tag_danger)
                    )
                }
            } else {
                binding.tvMenuFitBadge.visibility = View.GONE
            }

            // Detail cue
            binding.tvSeeDetailHint.text = when {
                menu.hasRecipe && menu.hasRecommendation -> "Lihat resep & tips ›"
                menu.hasRecipe -> "Lihat resep ›"
                menu.hasRecommendation -> "Lihat rekomendasi ›"
                else -> "Lihat detail ›"
            }

            // Custom menu actions
            if (menu.customId != null) {
                binding.btnEditCustomMenu.visibility = View.VISIBLE
                binding.btnDeleteCustomMenu.visibility = View.VISIBLE
                binding.btnEditCustomMenu.setOnClickListener {
                    onEditCustomMenu(menu)
                }
                binding.btnDeleteCustomMenu.setOnClickListener {
                    onDeleteCustomMenu(menu, binding.cardMenuRoot)
                }
            } else {
                binding.btnEditCustomMenu.visibility = View.GONE
                binding.btnDeleteCustomMenu.visibility = View.GONE
                binding.btnEditCustomMenu.setOnClickListener(null)
                binding.btnDeleteCustomMenu.setOnClickListener(null)
            }

            // Tap card to open recipe & recommendation sheet with Shared Element photo transition
            binding.cardMenuRoot.setOnClickListener {
                onOpenMenuDetail(menu, binding.cardMenuPhotoContainer)
            }

            // Quick log expense button
            binding.btnLogMenu.setOnClickListener {
                UiMotion.popIcon(binding.btnLogMenu)
                onLogMenu(menu)
            }
        }
    }

    companion object DiffCallback : DiffUtil.ItemCallback<MenuItem>() {
        override fun areItemsTheSame(oldItem: MenuItem, newItem: MenuItem) =
            oldItem.customId == newItem.customId &&
                oldItem.name == newItem.name &&
                oldItem.category == newItem.category

        override fun areContentsTheSame(oldItem: MenuItem, newItem: MenuItem) =
            oldItem == newItem
    }
}
