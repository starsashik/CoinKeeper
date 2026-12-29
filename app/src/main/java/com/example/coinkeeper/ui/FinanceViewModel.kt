package com.example.coinkeeper.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.coinkeeper.CoinKeeperApp
import com.example.coinkeeper.data.repository.FinanceState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

class FinanceViewModel(app: Application) : AndroidViewModel(app) {
    val repository = (app as CoinKeeperApp).repository
    val state = repository.state.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceState())
}
