package com.pocket.ledger

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pocket.ledger.service.capture.PendingNotifier
import com.pocket.ledger.ui.AppRoot
import com.pocket.ledger.ui.theme.LedgerTheme

class MainActivity : ComponentActivity() {

    private val openTxId = mutableStateOf<Long?>(null)
    private val openPending = mutableStateOf(false)

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PendingNotifier.ensureChannel(this)
        readIntent(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            LedgerTheme {
                val pendingTx = openTxId.value
                val pendingList = openPending.value
                AppRoot(
                    initialTxId = pendingTx,
                    initialPending = pendingList,
                    onTxConsumed = { openTxId.value = null },
                    onPendingConsumed = { openPending.value = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        if (intent == null) return
        openTxId.value = intent.getLongExtra(EXTRA_OPEN_TX_ID, 0L).takeIf { it > 0 }
        openPending.value = intent.getBooleanExtra(EXTRA_OPEN_PENDING, false)
    }

    companion object {
        /** 从"待确认账单"通知点进来时携带的流水 id */
        const val EXTRA_OPEN_TX_ID = "extra_open_tx_id"

        /** 从实时通知点进来时，直接打开"待确认列表" */
        const val EXTRA_OPEN_PENDING = "extra_open_pending"
    }
}
