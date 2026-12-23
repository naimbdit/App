package com.example.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.data.local.IpHistoryEntity
import com.example.databinding.ItemIpHistoryBinding
import com.example.util.CountryFlagHelper
import com.example.util.DateTimeHelper

class IpHistoryAdapter(
    private val onItemClick: (IpHistoryEntity) -> Unit
) : ListAdapter<IpHistoryEntity, IpHistoryAdapter.HistoryViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryViewHolder {
        val binding = ItemIpHistoryBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return HistoryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: HistoryViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class HistoryViewHolder(
        private val binding: ItemIpHistoryBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: IpHistoryEntity) {
            binding.tvHistoryFlag.text = CountryFlagHelper.toFlagEmoji(item.countryCode)
            binding.tvHistoryIp.text = item.ip
            val location = listOfNotNull(
                item.city.takeIf { it.isNotBlank() && it != "Unknown" },
                item.countryCode.takeIf { it.isNotBlank() } ?: item.country.takeIf { it.isNotBlank() }
            ).joinToString(", ").ifBlank { "Unknown" }
            binding.tvHistoryLocation.text = location
            binding.tvHistoryTime.text = DateTimeHelper.formatTwoLineDateTime(item.checkedAtMillis)
            binding.root.setOnClickListener { onItemClick(item) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<IpHistoryEntity>() {
            override fun areItemsTheSame(oldItem: IpHistoryEntity, newItem: IpHistoryEntity): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: IpHistoryEntity, newItem: IpHistoryEntity): Boolean =
                oldItem == newItem
        }
    }
}
