package com.example.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.data.model.NetworkToolType
import com.example.databinding.ItemNetworkToolBinding
import com.google.android.gms.ads.nativead.AdChoicesView
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView

class NetworkToolAdapter(
    private val tools: List<NetworkToolType>,
    private val onToolClick: (NetworkToolType) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        const val VIEW_TYPE_TOOL = 0
        const val VIEW_TYPE_NATIVE_AD = 1
        // Insert after the first 6 tools (3 balanced rows of 2), followed by remaining 4 tools (2 rows of 2)
        const val NATIVE_AD_INSERT_INDEX = 6
    }

    private var nativeAd: NativeAd? = null
    private var activeNativeAdView: NativeAdView? = null

    fun setNativeAd(ad: NativeAd?) {
        val hadAd = nativeAd != null
        val hasAd = ad != null
        if (nativeAd === ad) return
        nativeAd = ad
        val adPosition = nativeAdInsertPosition()
        when {
            !hadAd && hasAd -> notifyItemInserted(adPosition)
            hadAd && !hasAd -> {
                destroyActiveNativeAdView()
                notifyItemRemoved(adPosition)
            }
            hadAd && hasAd -> notifyItemChanged(adPosition)
        }
    }

    fun isNativeAdPosition(position: Int): Boolean {
        return nativeAd != null && position == nativeAdInsertPosition()
    }

    private fun nativeAdInsertPosition(): Int = NATIVE_AD_INSERT_INDEX.coerceAtMost(tools.size)

    fun destroyActiveNativeAdView() {
        activeNativeAdView?.destroy()
        activeNativeAdView = null
    }

    override fun getItemCount(): Int = tools.size + if (nativeAd != null) 1 else 0

    override fun getItemViewType(position: Int): Int {
        return if (isNativeAdPosition(position)) VIEW_TYPE_NATIVE_AD else VIEW_TYPE_TOOL
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_NATIVE_AD) {
            val adView = inflater.inflate(R.layout.layout_native_ad, parent, false) as NativeAdView
            NativeAdViewHolder(adView)
        } else {
            val binding = ItemNetworkToolBinding.inflate(inflater, parent, false)
            ToolViewHolder(binding)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is NativeAdViewHolder -> {
                val ad = nativeAd ?: return
                activeNativeAdView = holder.adView
                holder.bind(ad)
            }
            is ToolViewHolder -> {
                val toolIndex = if (nativeAd != null && position > nativeAdInsertPosition()) {
                    position - 1
                } else {
                    position
                }
                holder.bind(tools[toolIndex])
            }
        }
    }

    inner class ToolViewHolder(
        private val binding: ItemNetworkToolBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(tool: NetworkToolType) {
            binding.ivToolIcon.setImageResource(tool.iconRes)
            binding.tvToolTitle.setText(tool.titleRes)
            binding.tvToolSubtitle.setText(tool.subtitleRes)
            binding.root.setOnClickListener { onToolClick(tool) }
        }
    }

    class NativeAdViewHolder(val adView: NativeAdView) : RecyclerView.ViewHolder(adView) {
        private val advertiserView: TextView = adView.findViewById(R.id.ad_advertiser)
        private val adChoicesView: AdChoicesView = adView.findViewById(R.id.ad_choices_view)
        private val headlineView: TextView = adView.findViewById(R.id.ad_headline)
        private val bodyView: TextView = adView.findViewById(R.id.ad_body)
        private val ctaView: Button = adView.findViewById(R.id.ad_call_to_action)
        private val iconView: ImageView = adView.findViewById(R.id.ad_app_icon)
        private val mediaView: MediaView = adView.findViewById(R.id.ad_media)

        fun bind(nativeAd: NativeAd) {
            adView.advertiserView = advertiserView
            adView.adChoicesView = adChoicesView
            adView.headlineView = headlineView
            adView.bodyView = bodyView
            adView.callToActionView = ctaView
            adView.iconView = iconView
            adView.mediaView = mediaView

            headlineView.text = nativeAd.headline

            if (nativeAd.advertiser.isNullOrBlank()) {
                advertiserView.visibility = View.GONE
            } else {
                advertiserView.visibility = View.VISIBLE
                advertiserView.text = nativeAd.advertiser
            }

            if (nativeAd.body.isNullOrBlank()) {
                bodyView.visibility = View.GONE
            } else {
                bodyView.visibility = View.VISIBLE
                bodyView.text = nativeAd.body
            }

            if (nativeAd.callToAction.isNullOrBlank()) {
                ctaView.visibility = View.GONE
            } else {
                ctaView.visibility = View.VISIBLE
                ctaView.text = nativeAd.callToAction
            }

            if (nativeAd.icon == null) {
                iconView.visibility = View.GONE
            } else {
                iconView.visibility = View.VISIBLE
                iconView.setImageDrawable(nativeAd.icon?.drawable)
            }

            val mediaContent = nativeAd.mediaContent
            if (mediaContent != null && (mediaContent.hasVideoContent() || mediaContent.mainImage != null)) {
                mediaView.visibility = View.VISIBLE
                mediaView.mediaContent = mediaContent
            } else {
                mediaView.visibility = View.GONE
            }

            adView.setNativeAd(nativeAd)
        }
    }
}
