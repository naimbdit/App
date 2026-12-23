package com.example.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.example.BuildConfig
import com.example.IpCheckerApp
import com.example.R
import com.example.databinding.FragmentSettingsBinding
import com.example.ui.about.AboutActivity

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val app = requireActivity().application as IpCheckerApp
            app.preferencesManager.isNotificationsEnabled = granted
            updateNotificationsSubtitle(granted)
            Toast.makeText(
                requireContext(),
                if (granted) R.string.setting_notifications_enabled else R.string.setting_notifications_permission_needed,
                Toast.LENGTH_SHORT
            ).show()
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val prefs = (requireActivity().application as IpCheckerApp).preferencesManager

        // App Theme (Dark Mode)
        binding.switchDarkMode.isChecked = prefs.isDarkMode
        updateThemeSubtitle(prefs.isDarkMode)
        binding.switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            prefs.isDarkMode = isChecked
            updateThemeSubtitle(isChecked)
            AppCompatDelegate.setDefaultNightMode(
                if (isChecked) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            )
        }
        binding.rowTheme.setOnClickListener {
            binding.switchDarkMode.toggle()
        }

        // Auto Refresh
        binding.switchAutoRefresh.isChecked = prefs.isAutoRefreshEnabled
        binding.switchAutoRefresh.setOnCheckedChangeListener { _, isChecked ->
            prefs.isAutoRefreshEnabled = isChecked
        }
        binding.rowAutoRefresh.setOnClickListener {
            binding.switchAutoRefresh.toggle()
        }

        // Notifications (requests POST_NOTIFICATIONS runtime permission on Android 13+)
        updateNotificationsSubtitle(prefs.isNotificationsEnabled)
        binding.rowNotifications.setOnClickListener {
            val enable = !prefs.isNotificationsEnabled
            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    prefs.isNotificationsEnabled = true
                    updateNotificationsSubtitle(true)
                    Toast.makeText(requireContext(), R.string.setting_notifications_enabled, Toast.LENGTH_SHORT).show()
                } else {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                prefs.isNotificationsEnabled = enable
                updateNotificationsSubtitle(enable)
                Toast.makeText(
                    requireContext(),
                    if (enable) R.string.setting_notifications_enabled else R.string.setting_notifications_disabled,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        // About App
        binding.tvAboutVersion.text = getString(R.string.setting_about_sub, BuildConfig.VERSION_NAME)
        binding.rowAbout.setOnClickListener {
            startActivity(Intent(requireContext(), AboutActivity::class.java))
        }

        // Privacy Policy
        binding.rowPrivacy.setOnClickListener {
            startActivity(Intent(requireContext(), PrivacyPolicyActivity::class.java))
        }

        // Share App
        binding.rowShare.setOnClickListener {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.app_name))
                putExtra(Intent.EXTRA_TEXT, getString(R.string.share_app_message))
            }
            runCatching {
                startActivity(Intent.createChooser(shareIntent, getString(R.string.setting_share_title)))
            }.onFailure {
                Toast.makeText(requireContext(), R.string.error_no_browser, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateThemeSubtitle(isDark: Boolean) {
        binding.tvThemeSubtitle.setText(
            if (isDark) R.string.setting_theme_dark else R.string.setting_theme_light
        )
    }

    private fun updateNotificationsSubtitle(enabled: Boolean) {
        binding.tvNotificationsSubtitle.setText(
            if (enabled) R.string.setting_notifications_enabled else R.string.setting_notifications_sub
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
