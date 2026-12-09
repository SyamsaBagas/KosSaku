package com.bumbuhabang.kossaku.ui.target

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.databinding.ItemTargetBinding
import com.bumbuhabang.kossaku.util.CurrencyFormatter

class TargetAdapter(
    private val onAddSaving: (SavingsTarget) -> Unit,
    private val onDelete: (SavingsTarget) -> Unit
) : ListAdapter<SavingsTarget, TargetAdapter.ViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemTargetBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemTargetBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(target: SavingsTarget) {
            val context = binding.root.context
            binding.tvTargetName.text = target.name
            val categoryLabel = target.iconEmoji.trim()
            val tileColorRes = when (categoryLabel) {
                "Elektronik" -> R.color.tile_blue
                "Audio" -> R.color.tile_purple
                "Gadget" -> R.color.tile_mint
                "Pakaian" -> R.color.tile_orange
                "Kuliah" -> R.color.tile_lime
                else -> R.color.tile_teal_soft
            }
            ViewCompat.setBackgroundTintList(
                binding.layoutTargetIcon,
                ColorStateList.valueOf(ContextCompat.getColor(context, tileColorRes))
            )
            if (categoryLabel.isNotBlank()) {
                binding.tvTargetCategory.visibility = View.VISIBLE
                binding.tvTargetCategory.text = categoryLabel
            } else {
                binding.tvTargetCategory.visibility = View.GONE
            }

            binding.tvTargetProgress.text =
                "${CurrencyFormatter.format(target.savedAmount)} / ${CurrencyFormatter.format(target.targetAmount)}"

            val percent = if (target.targetAmount > 0) {
                ((target.savedAmount / target.targetAmount) * 100).toInt().coerceIn(0, 100)
            } else 0

            binding.progressTarget.progress = percent

            if (target.isCompleted) {
                binding.tvTargetPercent.text = "Selesai"
                binding.btnAddSaving.isEnabled = false
                binding.btnAddSaving.text = "Target Tercapai"
            } else {
                binding.tvTargetPercent.text = "$percent%"
                binding.btnAddSaving.isEnabled = true
                binding.btnAddSaving.text = "Tambah Tabungan"
            }

            binding.btnAddSaving.setOnClickListener { onAddSaving(target) }
            binding.btnDeleteTarget.setOnClickListener { onDelete(target) }
        }
    }

    companion object DiffCallback : DiffUtil.ItemCallback<SavingsTarget>() {
        override fun areItemsTheSame(oldItem: SavingsTarget, newItem: SavingsTarget) =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: SavingsTarget, newItem: SavingsTarget) =
            oldItem == newItem
    }
}
