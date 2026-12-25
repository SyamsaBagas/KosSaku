package com.bumbuhabang.kossaku.ui.transaction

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
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.databinding.ItemTransactionBinding
import com.bumbuhabang.kossaku.databinding.ItemTransactionDateHeaderBinding
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.bumbuhabang.kossaku.util.DateUtils
import java.io.File

sealed class TransactionListItem {
    data class DateHeader(val dateText: String) : TransactionListItem()
    data class Entry(val transaction: Transaction) : TransactionListItem()
}

class TransactionAdapter(
    private val onItemClick: (Transaction) -> Unit,
    private val onDeleteClick: (Transaction) -> Unit
) : ListAdapter<TransactionListItem, RecyclerView.ViewHolder>(DiffCallback) {

    private var lastAnimatedPosition = -1

    fun submitTransactions(transactions: List<Transaction>) {
        lastAnimatedPosition = -1
        if (transactions.isEmpty()) {
            submitList(emptyList())
            return
        }
        val groupedItems = ArrayList<TransactionListItem>(transactions.size + 6)
        var lastDateHeader: String? = null
        for (tx in transactions) {
            val dateHeader = DateUtils.formatFullDateHeader(tx.date)
            if (dateHeader != lastDateHeader) {
                groupedItems.add(TransactionListItem.DateHeader(dateHeader))
                lastDateHeader = dateHeader
            }
            groupedItems.add(TransactionListItem.Entry(tx))
        }
        submitList(groupedItems)
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is TransactionListItem.DateHeader -> VIEW_TYPE_HEADER
        is TransactionListItem.Entry -> VIEW_TYPE_ENTRY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_HEADER) {
            DateHeaderViewHolder(ItemTransactionDateHeaderBinding.inflate(inflater, parent, false))
        } else {
            val entryBinding = ItemTransactionBinding.inflate(inflater, parent, false)
            UiMotion.attachPressBounce(entryBinding.root, pressedScale = 0.98f)
            EntryViewHolder(entryBinding)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is TransactionListItem.DateHeader -> (holder as DateHeaderViewHolder).bind(item.dateText)
            is TransactionListItem.Entry -> (holder as EntryViewHolder).bind(item.transaction)
        }
        if (position > lastAnimatedPosition && position < 10) {
            lastAnimatedPosition = position
            UiMotion.animateListItemEntrance(holder.itemView, position)
        }
    }

    class DateHeaderViewHolder(
        private val binding: ItemTransactionDateHeaderBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(dateText: String) {
            binding.tvDateGroupTitle.text = dateText
        }
    }

    inner class EntryViewHolder(
        private val binding: ItemTransactionBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(transaction: Transaction) {
            val context = binding.root.context
            val imageFile = transaction.imagePath
                ?.takeIf { it.isNotBlank() }
                ?.let(::File)
                ?.takeIf { it.exists() }

            if (imageFile != null) {
                binding.cardThumb.visibility = View.VISIBLE
                binding.layoutCircleBadge.visibility = View.GONE
                binding.ivTransactionThumb.load(imageFile) {
                    size(120, 120)
                    crossfade(150)
                }
                binding.tvPhotoBadge.visibility = View.VISIBLE
            } else {
                binding.ivTransactionThumb.dispose()
                binding.cardThumb.visibility = View.GONE
                binding.layoutCircleBadge.visibility = View.VISIBLE
                binding.ivTransactionThumb.setImageDrawable(null)
                binding.tvPhotoBadge.visibility = View.GONE
                binding.tvCategoryBadge.text = getCategoryCode(transaction.category, transaction.isExpense)
            }

            binding.tvTransactionMeta.text = getCategoryLabel(transaction.category)
            binding.tvTransactionDesc.text = transaction.description
            val timeStr = DateUtils.formatTimeOnly(transaction.date)

            if (transaction.isExpense) {
                binding.tvTransactionAmount.text = "-${CurrencyFormatter.format(transaction.amount)}"
                binding.tvTransactionAmount.setTextColor(ContextCompat.getColor(context, R.color.expense_red))
                binding.tvTransactionStatus.text = "Tercatat • $timeStr"
            } else {
                binding.tvTransactionAmount.text = "+${CurrencyFormatter.format(transaction.amount)}"
                binding.tvTransactionAmount.setTextColor(ContextCompat.getColor(context, R.color.income_green))
                binding.tvTransactionStatus.text = "Masuk • $timeStr"
            }

            binding.root.setOnClickListener {
                onItemClick(transaction)
            }
            binding.root.setOnLongClickListener {
                onDeleteClick(transaction)
                true
            }
        }
    }

    companion object DiffCallback : DiffUtil.ItemCallback<TransactionListItem>() {
        private const val VIEW_TYPE_HEADER = 0
        private const val VIEW_TYPE_ENTRY = 1

        override fun areItemsTheSame(oldItem: TransactionListItem, newItem: TransactionListItem): Boolean {
            return when {
                oldItem is TransactionListItem.DateHeader && newItem is TransactionListItem.DateHeader ->
                    oldItem.dateText == newItem.dateText
                oldItem is TransactionListItem.Entry && newItem is TransactionListItem.Entry ->
                    oldItem.transaction.id == newItem.transaction.id
                else -> false
            }
        }

        override fun areContentsTheSame(oldItem: TransactionListItem, newItem: TransactionListItem): Boolean =
            oldItem == newItem

        fun getCategoryCode(category: String, isExpense: Boolean = true): String = when (category) {
            "makan" -> "MK"
            "transport" -> "TR"
            "jajan" -> "JJ"
            "laundry" -> "LD"
            "pulsa" -> "PL"
            "tabungan" -> "TB"
            "kiriman" -> "KR"
            "freelance" -> "FL"
            "bonus" -> "BN"
            "beasiswa" -> "BS"
            "pemasukan" -> "MS"
            else -> if (isExpense) "LN" else "MS"
        }

        fun getCategoryLabel(category: String): String = when (category) {
            "makan" -> "Makan"
            "transport" -> "Transport"
            "jajan" -> "Jajan"
            "laundry" -> "Laundry"
            "pulsa" -> "Pulsa"
            "tabungan" -> "Tabungan Target"
            "kiriman" -> "Kiriman"
            "freelance" -> "Freelance"
            "bonus" -> "Bonus"
            "beasiswa" -> "Beasiswa"
            "pemasukan" -> "Pemasukan"
            else -> "Lainnya"
        }
    }
}
