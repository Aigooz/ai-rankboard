package com.ai.rankboard.ui.devices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ai.rankboard.RankboardApp
import com.ai.rankboard.data.HardwareSnapshotDto
import com.ai.rankboard.data.LeaderboardRepository
import com.ai.rankboard.data.SnapshotUpdateStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DeviceUiState(
    val hardware: HardwareSnapshotDto? = null,
    val refreshing: Boolean = false,
    val message: String = "",
)

class DeviceViewModel(
    private val repository: LeaderboardRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(DeviceUiState(hardware = repository.hardware()))
    val state: StateFlow<DeviceUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.hardwareFlow().collect { hardware ->
                if (hardware != null) _state.update { it.copy(hardware = hardware) }
            }
        }
    }

    fun refresh() {
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true, message = "") }
        viewModelScope.launch {
            val result = runCatching { repository.refreshSnapshot() }.getOrElse {
                _state.update {
                    it.copy(refreshing = false, message = "刷新失败，已保留本地设备资料")
                }
                return@launch
            }
            _state.update {
                it.copy(
                    refreshing = false,
                    message = when (result.status) {
                        SnapshotUpdateStatus.UPDATED,
                        SnapshotUpdateStatus.UP_TO_DATE,
                        SnapshotUpdateStatus.SKIPPED -> result.message
                        SnapshotUpdateStatus.ERROR -> "刷新失败，已保留本地设备资料"
                    },
                )
            }
        }
    }

    companion object {
        fun factory(app: RankboardApp): ViewModelProvider.Factory = viewModelFactory {
            initializer { DeviceViewModel(app.repository) }
        }
    }
}
