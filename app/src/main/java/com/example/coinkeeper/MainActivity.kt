package com.example.coinkeeper

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.coinkeeper.databinding.ActivityMainBinding
import com.example.coinkeeper.ui.FinanceViewModel
import com.example.coinkeeper.ui.FinanceDialogs
import com.example.coinkeeper.data.local.Owners
import com.example.coinkeeper.profile.ProfileStore
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.example.coinkeeper.ui.perform
import com.example.coinkeeper.ui.dashboard.DashboardFragment
import com.example.coinkeeper.ui.transactions.HistoryFragment
import com.example.coinkeeper.ui.regular.RegularFragment
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    val finance: FinanceViewModel by viewModels()
    private var setupOpen = false
    private var profilePromptOpen = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        binding.bottomNav.setOnItemSelectedListener { item ->
            val fragment = when (item.itemId) {
                R.id.nav_home -> DashboardFragment()
                R.id.nav_history -> HistoryFragment()
                R.id.nav_regular -> RegularFragment()
                R.id.nav_analytics -> com.example.coinkeeper.ui.extra.AnalyticsFragment()
                R.id.nav_more -> com.example.coinkeeper.ui.extra.MoreFragment()
                else -> return@setOnItemSelectedListener false
            }
            if (supportFragmentManager.findFragmentById(R.id.fragment_container)?.javaClass != fragment.javaClass) {
                supportFragmentManager.beginTransaction().replace(R.id.fragment_container, fragment).commit()
            }
            true
        }
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.fragment_container, DashboardFragment()).commit()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                finance.state.collect { state ->
                    com.example.coinkeeper.worker.IncomeReminder.update(this@MainActivity,state)
                    if (state.loaded && state.ledger == null && !setupOpen) {
                        setupOpen = true
                        FinanceDialogs(this@MainActivity).setup {
                            setupOpen = false
                            if (finance.state.value.ledger != null && ProfileStore.getOwner(this@MainActivity) == null) {
                                showProfilePicker(required = true)
                            }
                        }
                    } else if (state.loaded && state.ledger != null && !setupOpen && ProfileStore.getOwner(this@MainActivity) == null && !profilePromptOpen) {
                        showProfilePicker(required = true)
                    }
                }
            }
        }
    }
    override fun onResume() { super.onResume(); perform { finance.repository.processSubscriptions() } }
    fun openRegular() { binding.bottomNav.selectedItemId = R.id.nav_regular }

    fun showProfilePicker(required: Boolean = false) {
        if (profilePromptOpen) return
        profilePromptOpen = true
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Кто пользуется этим телефоном?")
            .setItems(arrayOf("Парень · Саша", "Девушка · Даша")) { d, which ->
                ProfileStore.setOwner(this, if (which == 0) Owners.SASHA else Owners.DASHA)
                profilePromptOpen = false
                d.dismiss()
            }
            .setCancelable(!required)
            .create()
        dialog.setOnCancelListener { profilePromptOpen = false }
        dialog.setOnDismissListener { profilePromptOpen = false }
        dialog.show()
    }
}
