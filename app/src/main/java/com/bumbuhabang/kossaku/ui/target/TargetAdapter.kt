package com.bumbuhabang.kossaku.ui.target

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.databinding.ItemTargetBinding
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.util.CurrencyFormatter

class TargetAdapter(
    private val onOpenDetail: (SavingsTarget, View) -> Unit
) : ListAdapter<SavingsTarget, TargetAdapter.ViewHolder>(DiffCallback) {

    private var lastAnimatedPosition = -1

    override fun submitList(list: List<SavingsTarget>?) {
        lastAnimatedPosition = -1
        super.submitList(list)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemTargetBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        UiMotion.attachPressBounce(binding.cardPocketRoot, pressedScale = 0.97f)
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
        private val binding: ItemTargetBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(target: SavingsTarget) {
            val context = binding.root.context

            binding.cardPocketRoot.animate().cancel()
            binding.cardPocketRoot.alpha = 1f
            binding.cardPocketRoot.translationX = 0f
            binding.cardPocketRoot.translationY = 0f
            binding.cardPocketRoot.scaleX = 1f
            binding.cardPocketRoot.scaleY = 1f

            val styleKey = PocketGroup.inferVisualStyle("${target.name} ${target.iconEmoji}")
            val (bgColorRes, fgColorRes, iconRes) = when (styleKey) {
                PocketGroup.JAJAN -> Triple(R.color.ks_pocket_jajan_bg, R.color.ks_pocket_jajan_fg, R.drawable.ic_menu_food)
                PocketGroup.NABUNG -> Triple(R.color.ks_pocket_nabung_bg, R.color.ks_pocket_nabung_fg, R.drawable.ic_target)
                PocketGroup.KEBUTUHAN -> Triple(R.color.ks_pocket_kebutuhan_bg, R.color.ks_pocket_kebutuhan_fg, R.drawable.ic_wallet)
                PocketGroup.DARURAT -> Triple(R.color.ks_pocket_darurat_bg, R.color.ks_pocket_darurat_fg, R.drawable.ic_brankas)
                PocketGroup.HIBURAN -> Triple(R.color.ks_pocket_hiburan_bg, R.color.ks_pocket_hiburan_fg, R.drawable.ic_receipt)
                else -> Triple(R.color.ks_pocket_lainnya_bg, R.color.ks_pocket_lainnya_fg, R.drawable.ic_wallet)
            }

            val bgColor = ContextCompat.getColor(context, bgColorRes)
            val fgColor = ContextCompat.getColor(context, fgColorRes)

            ViewCompat.setBackgroundTintList(binding.layoutTargetIcon, ColorStateList.valueOf(bgColor))
            binding.ivTargetIcon.setImageResource(iconRes)
            ImageViewCompat.setImageTintList(binding.ivTargetIcon, ColorStateList.valueOf(fgColor))

            binding.tvTargetName.text = target.name
            val purposeText = target.iconEmoji.trim()
            if (purposeText.isNotBlank()) {
                binding.tvTargetCategory.visibility = View.VISIBLE
                binding.tvTargetCategory.text = purposeText
            } else {
                binding.tvTargetCategory.visibility = View.GONE
            }

            binding.tvTargetSaved.text = CurrencyFormatter.format(target.savedAmount)
            binding.tvTargetGoal.text = "Target ${CurrencyFormatter.format(target.targetAmount)}"

            val percent = if (target.targetAmount > 0.0) {
                ((target.savedAmount / target.targetAmount) * 100).toInt().coerceIn(0, 100)
            } else {
                0
            }
            UiMotion.animateProgress(binding.progressTarget, percent)

            if (target.isCompleted) {
                binding.tvTargetPercent.text = "Tercapai"
                binding.tvTargetPercent.setTextColor(ContextCompat.getColor(context, R.color.ks_pocket_nabung_fg))
            } else {
                binding.tvTargetPercent.text = "$percent%"
                binding.tvTargetPercent.setTextColor(fgColor)
            }

            binding.cardPocketRoot.setOnClickListener {
                onOpenDetail(target, binding.cardPocketRoot)
            }
        }
    }

    companion object DiffCallback : DiffUtil.ItemCallback<SavingsTarget>() {
        override fun areItemsTheSame(oldItem: SavingsTarget, newItem: SavingsTarget) =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: SavingsTarget, newItem: SavingsTarget) =
            oldItem == newItem
    }
}
