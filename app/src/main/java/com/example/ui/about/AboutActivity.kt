package com.example.ui.about

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.BuildConfig
import com.example.R
import com.example.databinding.ActivityAboutBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AboutActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAboutBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(sysBars.left, sysBars.top, sysBars.right, sysBars.bottom)
            insets
        }

        binding.btnAboutBack.setOnClickListener { finish() }
        binding.tvAboutVersionValue.text = BuildConfig.VERSION_NAME

        binding.rowAboutWebsite.setOnClickListener {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, getString(R.string.developer_website).toUri()))
            }.onFailure {
                Toast.makeText(this, R.string.error_no_browser, Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnRateUs.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.btn_rate_us)
                .setMessage(R.string.rate_dialog_msg)
                .setPositiveButton(R.string.action_open_store) { _, _ ->
                    runCatching {
                        startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                "market://details?id=$packageName".toUri()
                            )
                        )
                    }.onFailure {
                        runCatching {
                            startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    "https://play.google.com/store/apps/details?id=$packageName".toUri()
                                )
                            )
                        }
                    }
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
    }
}
