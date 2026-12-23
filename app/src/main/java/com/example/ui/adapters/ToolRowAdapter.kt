package com.example.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.data.model.RowColorType
import com.example.data.model.ToolRow
import com.example.databinding.ItemToolRowBinding

class ToolRowAdapter : ListAdapter<ToolRow, ToolRowAdapter.RowViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowViewHolder {
        val binding = ItemToolRowBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return RowViewHolder(binding)
    }

    override fun onBindViewHolder(holder: RowViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class RowViewHolder(
        private val binding: ItemToolRowBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: ToolRow) {
            binding.tvRowLabel.text = row.label
            binding.tvRowValue.text = row.value
            val colorRes = when (row.valueColorType) {
                RowColorType.NORMAL -> R.color.text_primary
                RowColorType.ACCENT -> R.color.accent_cyan
                RowColorType.SUCCESS -> R.color.status_success
                RowColorType.WARNING -> R.color.status_warning
                RowColorType.ERROR -> R.color.status_error
            }
            binding.tvRowValue.setTextColor(ContextCompat.getColor(binding.root.context, colorRes))
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<ToolRow>() {
            override fun areItemsTheSame(oldItem: ToolRow, newItem: ToolRow): Boolean =
                oldItem.label == newItem.label && oldItem.value == newItem.value

            override fun areContentsTheSame(oldItem: ToolRow, newItem: ToolRow): Boolean =
                oldItem == newItem
        }
    }
}
