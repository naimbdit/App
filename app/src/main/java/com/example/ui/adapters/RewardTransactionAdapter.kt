package com.example.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.data.local.RewardTransactionEntity
import com.example.databinding.ItemRewardTransactionBinding
import com.example.util.DateTimeHelper

class RewardTransactionAdapter :
    ListAdapter<RewardTransactionEntity, RewardTransactionAdapter.TransactionViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TransactionViewHolder {
        val binding = ItemRewardTransactionBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return TransactionViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TransactionViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class TransactionViewHolder(
        private val binding: ItemRewardTransactionBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: RewardTransactionEntity) {
            val sign = if (item.pointsDelta >= 0) "+" else ""
            binding.tvRewardDelta.text = binding.root.context.getString(
                com.example.R.string.reward_delta_format,
                sign,
                item.pointsDelta
            )
            binding.tvRewardTitle.text = item.title
            binding.tvRewardTime.text = DateTimeHelper.formatRelativeDateTime(item.createdAtMillis)
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<RewardTransactionEntity>() {
            override fun areItemsTheSame(
                oldItem: RewardTransactionEntity,
                newItem: RewardTransactionEntity
            ): Boolean = oldItem.id == newItem.id

            override fun areContentsTheSame(
                oldItem: RewardTransactionEntity,
                newItem: RewardTransactionEntity
            ): Boolean = oldItem == newItem
        }
    }
}
