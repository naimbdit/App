package com.example

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.databinding.ActivityMainBinding
import com.example.ui.history.HistoryFragment
import com.example.ui.home.HomeFragment
import com.example.ui.rewards.RewardsFragment
import com.example.ui.settings.SettingsFragment
import com.example.ui.tools.ToolsFragment
import com.example.viewmodel.IpViewModel

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: IpViewModel by viewModels()
    private var currentTabId: Int = R.id.nav_home

    private val homeFragment by lazy {
        supportFragmentManager.findFragmentByTag(TAG_HOME) as? HomeFragment ?: HomeFragment()
    }
    private val toolsFragment by lazy {
        supportFragmentManager.findFragmentByTag(TAG_TOOLS) as? ToolsFragment ?: ToolsFragment()
    }
    private val rewardsFragment by lazy {
        supportFragmentManager.findFragmentByTag(TAG_REWARDS) as? RewardsFragment ?: RewardsFragment()
    }
    private val historyFragment by lazy {
        supportFragmentManager.findFragmentByTag(TAG_HISTORY) as? HistoryFragment ?: HistoryFragment()
    }
    private val settingsFragment by lazy {
        supportFragmentManager.findFragmentByTag(TAG_SETTINGS) as? SettingsFragment ?: SettingsFragment()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { v, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(sysBars.left, sysBars.top, sysBars.right, sysBars.bottom)
            insets
        }

        currentTabId = savedInstanceState?.getInt(KEY_CURRENT_TAB, R.id.nav_home) ?: R.id.nav_home

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .add(R.id.fragment_container, homeFragment, TAG_HOME)
                .commitNow()
        }

        binding.bottomNavigation.setOnItemSelectedListener { item ->
            switchToTab(item.itemId)
            true
        }
        binding.bottomNavigation.selectedItemId = currentTabId

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentTabId != R.id.nav_home) {
                    binding.bottomNavigation.selectedItemId = R.id.nav_home
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    fun selectTab(menuItemId: Int) {
        binding.bottomNavigation.selectedItemId = menuItemId
    }

    private fun switchToTab(itemId: Int) {
        val (target, tag) = when (itemId) {
            R.id.nav_home -> homeFragment to TAG_HOME
            R.id.nav_tools -> toolsFragment to TAG_TOOLS
            R.id.nav_rewards -> rewardsFragment to TAG_REWARDS
            R.id.nav_history -> historyFragment to TAG_HISTORY
            R.id.nav_settings -> settingsFragment to TAG_SETTINGS
            else -> homeFragment to TAG_HOME
        }

        val fm = supportFragmentManager
        if (fm.isStateSaved) return
        val tx = fm.beginTransaction().setCustomAnimations(
            android.R.anim.fade_in,
            android.R.anim.fade_out
        )

        fm.fragments.forEach { fragment ->
            if (fragment != target && !fragment.isHidden) {
                tx.hide(fragment)
            }
        }

        if (target.isAdded) {
            tx.show(target)
        } else {
            tx.add(R.id.fragment_container, target, tag)
        }
        tx.commit()
        currentTabId = itemId

        // Respect Auto Refresh preference when returning to Home (throttled to avoid duplicate requests)
        if (itemId == R.id.nav_home) {
            val prefs = (application as IpCheckerApp).preferencesManager
            if (prefs.isAutoRefreshEnabled) {
                viewModel.refreshIp(saveToHistory = true, isAutoRefresh = true)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_CURRENT_TAB, currentTabId)
    }

    companion object {
        private const val KEY_CURRENT_TAB = "key_current_tab"
        private const val TAG_HOME = "tab_home"
        private const val TAG_TOOLS = "tab_tools"
        private const val TAG_REWARDS = "tab_rewards"
        private const val TAG_HISTORY = "tab_history"
        private const val TAG_SETTINGS = "tab_settings"
    }
}
