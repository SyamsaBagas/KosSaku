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
import com.bumbuhabang.kossaku.data.model.MenuItem
import com.bumbuhabang.kossaku.databinding.ItemMenuBinding
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.bumbuhabang.kossaku.util.MenuDataProvider

class MenuAdapter(
    private val onLogMenu: (MenuItem) -> Unit,
    private val onDeleteCustomMenu: (MenuItem) -> Unit = {}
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
        UiMotion.attachPressBounce(binding.btnLogMenu, binding.btnDeleteCustomMenu, pressedScale = 0.94f)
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
            binding.tvMenuName.text = menu.name
            val catLabel = MenuDataProvider.getCategoryLabel(menu.category)
            binding.tvMenuCategory.text = if (menu.customId != null) "$catLabel · Custom" else catLabel
            binding.tvMenuPrice.text = CurrencyFormatter.format(menu.price)
            binding.ivMenuPhoto.contentDescription = menu.name

            if (menu.imageUrl.isNotBlank()) {
                binding.ivMenuPhoto.load(menu.imageUrl) {
                    crossfade(200)
                    size(256, 256)
                }
            } else {
                binding.ivMenuPhoto.dispose()
                binding.ivMenuPhoto.setImageDrawable(null)
            }

            if (menu.isTanggalTua) {
                binding.tvMenuTag.visibility = View.VISIBLE
                binding.tvMenuTag.text = "Hemat"
            } else {
                binding.tvMenuTag.visibility = View.GONE
            }

            if (hasBudgetConfigured) {
                binding.tvMenuFitBadge.visibility = View.VISIBLE
                val ctx = binding.root.context
                if (menu.price <= remainingAllowance) {
                    binding.tvMenuFitBadge.text = "Muat jatah"
                    binding.tvMenuFitBadge.setBackgroundResource(R.drawable.bg_category_chip)
                    binding.tvMenuFitBadge.setTextColor(
                        ContextCompat.getColor(ctx, R.color.income_green)
                    )
                } else {
                    binding.tvMenuFitBadge.text = "Lewat jatah"
                    binding.tvMenuFitBadge.setBackgroundResource(R.drawable.bg_warning_banner)
                    binding.tvMenuFitBadge.setTextColor(
                        ContextCompat.getColor(ctx, R.color.expense_red)
                    )
                }
            } else {
                binding.tvMenuFitBadge.visibility = View.GONE
            }

            if (menu.customId != null) {
                binding.btnDeleteCustomMenu.visibility = View.VISIBLE
                binding.btnDeleteCustomMenu.setOnClickListener {
                    onDeleteCustomMenu(menu)
                }
            } else {
                binding.btnDeleteCustomMenu.visibility = View.GONE
                binding.btnDeleteCustomMenu.setOnClickListener(null)
            }

            binding.btnLogMenu.setOnClickListener {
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
