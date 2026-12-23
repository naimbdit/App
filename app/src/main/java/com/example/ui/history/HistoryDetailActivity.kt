package com.example.ui.history

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.IpCheckerApp
import com.example.R
import com.example.data.model.RowColorType
import com.example.data.model.ToolRow
import com.example.databinding.ActivityHistoryDetailBinding
import com.example.ui.adapters.ToolRowAdapter
import com.example.util.CountryFlagHelper
import com.example.util.DateTimeHelper
import kotlinx.coroutines.launch

class HistoryDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHistoryDetailBinding
    private val rowAdapter = ToolRowAdapter()
    private var currentIp: String = ""
    private var entryId: Long = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityHistoryDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(sysBars.left, sysBars.top, sysBars.right, sysBars.bottom)
            insets
        }

        entryId = intent.getLongExtra(EXTRA_HISTORY_ID, -1L)
        binding.btnHistoryDetailBack.setOnClickListener { finish() }
        binding.rvHistoryDetailRows.layoutManager = LinearLayoutManager(this)
        binding.rvHistoryDetailRows.adapter = rowAdapter

        binding.btnDetailCopyIp.setOnClickListener {
            if (currentIp.isNotBlank()) {
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("Public IP", currentIp))
                Toast.makeText(this, R.string.ip_copied, Toast.LENGTH_SHORT).show()
            }
        }

        val app = application as IpCheckerApp
        binding.btnHistoryDetailDelete.setOnClickListener {
            if (entryId > 0) {
                lifecycleScope.launch {
                    app.ipRepository.deleteHistoryItem(entryId)
                    finish()
                }
            }
        }

        if (entryId > 0) {
            lifecycleScope.launch {
                val entity = app.ipRepository.getHistoryById(entryId)
                if (entity == null) {
                    finish()
                    return@launch
                }
                currentIp = entity.ip
                binding.tvDetailFlag.text = CountryFlagHelper.toFlagEmoji(entity.countryCode)
                binding.tvDetailIp.text = entity.ip
                binding.tvDetailTime.text = DateTimeHelper.formatRelativeDateTime(entity.checkedAtMillis)

                val securityText = when {
                    entity.vpnDetected && entity.proxyDetected -> "VPN & Proxy Signals"
                    entity.vpnDetected -> "VPN Signal Detected"
                    entity.proxyDetected -> "Proxy Signal Detected"
                    else -> "No VPN / Proxy Detected"
                }
                val securityColor = if (entity.vpnDetected || entity.proxyDetected) {
                    RowColorType.WARNING
                } else RowColorType.SUCCESS

                rowAdapter.submitList(
                    listOf(
                        ToolRow("IP Type", entity.ipType, RowColorType.ACCENT),
                        ToolRow("Country", "${entity.country} (${entity.countryCode.ifBlank { "—" }})", RowColorType.NORMAL),
                        ToolRow("Region", entity.region, RowColorType.NORMAL),
                        ToolRow("City", entity.city, RowColorType.NORMAL),
                        ToolRow("ISP", entity.isp, RowColorType.NORMAL),
                        ToolRow("Organization", entity.org, RowColorType.NORMAL),
                        ToolRow("ASN", entity.asn, RowColorType.NORMAL),
                        ToolRow("Timezone", entity.timezone, RowColorType.NORMAL),
                        ToolRow("Connection", entity.connectionType, RowColorType.NORMAL),
                        ToolRow("DNS", entity.dnsServers.ifBlank { "Unknown" }, RowColorType.NORMAL),
                        ToolRow("Security Status", securityText, securityColor)
                    )
                )
            }
        } else {
            finish()
        }
    }

    companion object {
        private const val EXTRA_HISTORY_ID = "extra_history_id"

        fun createIntent(context: Context, historyId: Long): Intent =
            Intent(context, HistoryDetailActivity::class.java).apply {
                putExtra(EXTRA_HISTORY_ID, historyId)
            }
    }
}
