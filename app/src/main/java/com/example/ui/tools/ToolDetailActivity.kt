package com.example.ui.tools

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.IpCheckerApp
import com.example.R
import com.example.data.model.DiagnosticReport
import com.example.data.model.NetworkToolType
import com.example.data.model.RowColorType
import com.example.data.model.SecurityLevel
import com.example.data.model.ToolRow
import com.example.databinding.ActivityToolDetailBinding
import com.example.ui.adapters.ToolRowAdapter
import com.example.util.CountryFlagHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

class ToolDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityToolDetailBinding
    private lateinit var toolType: NetworkToolType
    private val rowAdapter = ToolRowAdapter()
    private var activeJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityToolDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(sysBars.left, sysBars.top, sysBars.right, sysBars.bottom)
            insets
        }

        toolType = NetworkToolType.fromId(intent.getStringExtra(EXTRA_TOOL_ID))

        binding.btnToolBack.setOnClickListener { finish() }
        binding.ivToolHeaderIcon.setImageResource(toolType.iconRes)
        binding.tvToolHeaderTitle.setText(toolType.titleRes)

        binding.rvToolResults.layoutManager = LinearLayoutManager(this)
        binding.rvToolResults.adapter = rowAdapter

        if (toolType.requiresInput) {
            binding.layoutToolInput.visibility = View.VISIBLE
            binding.etToolQuery.setHint(toolType.inputHintRes)
            when (toolType) {
                NetworkToolType.DNS_LOOKUP -> binding.etToolQuery.setText("google.com")
                NetworkToolType.PING_TEST -> binding.etToolQuery.setText("1.1.1.1")
                else -> {}
            }
            binding.etToolQuery.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    hideKeyboard()
                    runTool()
                    true
                } else false
            }
        }

        binding.btnRunTool.setOnClickListener {
            hideKeyboard()
            runTool()
        }

        // Auto-run diagnostic tests on open for instant value (except speed test which uses bandwidth)
        if (toolType != NetworkToolType.SPEED_TEST) {
            runTool()
        }
    }

    private fun runTool() {
        activeJob?.cancel()
        val app = application as IpCheckerApp
        val query = binding.etToolQuery.text?.toString().orEmpty()

        setLoading(true)
        binding.cardToolError.visibility = View.GONE
        binding.cardToolSummary.visibility = View.GONE
        binding.cardToolRows.visibility = View.GONE
        binding.tvToolDisclaimer.visibility = View.GONE
        binding.cardSpeedLive.visibility =
            if (toolType == NetworkToolType.SPEED_TEST) View.VISIBLE else View.GONE

        activeJob = lifecycleScope.launch {
            val result: Result<DiagnosticReport> = when (toolType) {
                NetworkToolType.IP_LOOKUP -> {
                    app.ipRepository.lookupSpecificIp(query).map { info ->
                        DiagnosticReport(
                            headline = "${CountryFlagHelper.toFlagEmoji(info.countryCode)} ${info.ip}",
                            summary = "${info.city}, ${info.country}",
                            level = info.security.level,
                            rows = listOf(
                                ToolRow("IP Address", info.ip, RowColorType.ACCENT),
                                ToolRow("Type", info.ipType, RowColorType.NORMAL),
                                ToolRow("Country", "${info.country} (${info.countryCode})", RowColorType.NORMAL),
                                ToolRow("Region", info.region, RowColorType.NORMAL),
                                ToolRow("City", info.city, RowColorType.NORMAL),
                                ToolRow("Continent", info.continent, RowColorType.NORMAL),
                                ToolRow("ISP", info.isp, RowColorType.NORMAL),
                                ToolRow("Organization", info.org, RowColorType.NORMAL),
                                ToolRow("ASN", info.asn, RowColorType.NORMAL),
                                ToolRow("Domain", info.domain, RowColorType.NORMAL),
                                ToolRow("Timezone", info.timezone, RowColorType.NORMAL),
                                ToolRow(
                                    "Coordinates",
                                    if (info.latitude != null && info.longitude != null) {
                                        String.format(Locale.US, "%.4f, %.4f", info.latitude, info.longitude)
                                    } else "Unknown",
                                    RowColorType.NORMAL
                                )
                            )
                        )
                    }
                }
                NetworkToolType.DNS_LOOKUP -> app.networkRepository.runDnsLookup(query)
                NetworkToolType.PING_TEST -> app.networkRepository.runPingTest(query)
                NetworkToolType.SPEED_TEST -> app.networkRepository.runSpeedTest { phase, percent, mbps ->
                    binding.tvSpeedPhase.text = phase
                    binding.progressSpeedHorizontal.progress = percent
                    binding.tvSpeedLiveValue.text = String.format(Locale.US, "%.2f Mbps", mbps)
                }
                NetworkToolType.VPN_CHECK -> app.networkRepository.runVpnCheck()
                NetworkToolType.PROXY_CHECK -> app.networkRepository.runProxyCheck()
                NetworkToolType.DNS_LEAK -> app.networkRepository.runDnsLeakTest()
                NetworkToolType.WEBRTC_TEST -> app.networkRepository.runWebRtcTest()
                NetworkToolType.IPV4_TEST -> app.networkRepository.runIpv4Test()
                NetworkToolType.IPV6_TEST -> app.networkRepository.runIpv6Test()
            }

            setLoading(false)
            result.onSuccess { report ->
                renderReport(report)
            }.onFailure { err ->
                binding.cardSpeedLive.visibility = View.GONE
                binding.cardToolError.visibility = View.VISIBLE
                binding.tvToolErrorMsg.text =
                    err.localizedMessage ?: getString(R.string.error_network_generic)
                binding.tvBtnRunTool.setText(R.string.btn_retry)
            }
        }
    }

    private fun renderReport(report: DiagnosticReport) {
        val (bgRes, tintRes) = when (report.level) {
            SecurityLevel.SAFE -> R.drawable.bg_security_safe to R.color.status_success
            SecurityLevel.WARNING -> R.drawable.bg_security_warn to R.color.status_warning
            SecurityLevel.DANGER -> R.drawable.bg_security_danger to R.color.status_error
            else -> R.drawable.bg_card_rounded to R.color.accent_cyan
        }
        binding.cardToolSummary.setBackgroundResource(bgRes)
        val tintColor = ContextCompat.getColor(this, tintRes)
        binding.ivToolSummaryIcon.setColorFilter(tintColor)
        binding.tvToolHeadline.text = report.headline
        binding.tvToolSummaryDesc.text = report.summary
        binding.cardToolSummary.visibility = View.VISIBLE

        rowAdapter.submitList(report.rows)
        binding.cardToolRows.visibility = if (report.rows.isNotEmpty()) View.VISIBLE else View.GONE

        if (!report.disclaimer.isNullOrBlank()) {
            binding.tvToolDisclaimer.text = report.disclaimer
            binding.tvToolDisclaimer.visibility = View.VISIBLE
        } else {
            binding.tvToolDisclaimer.visibility = View.GONE
        }
        binding.tvBtnRunTool.setText(R.string.btn_run_test)
    }

    private fun setLoading(loading: Boolean) {
        binding.btnRunTool.isEnabled = !loading
        binding.progressToolBtn.visibility = if (loading) View.VISIBLE else View.GONE
        binding.tvBtnRunTool.setText(
            if (loading) R.string.btn_running_test else R.string.btn_run_test
        )
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.root.windowToken, 0)
    }

    override fun onDestroy() {
        activeJob?.cancel()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_TOOL_ID = "extra_tool_id"

        fun createIntent(context: Context, toolType: NetworkToolType): Intent =
            Intent(context, ToolDetailActivity::class.java).apply {
                putExtra(EXTRA_TOOL_ID, toolType.id)
            }
    }
}
