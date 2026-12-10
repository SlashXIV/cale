package com.gabrielifrim.cale.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.gabrielifrim.cale.MainActivity
import com.gabrielifrim.cale.R
import com.gabrielifrim.cale.core.domain.model.FileOpType
import com.gabrielifrim.cale.core.domain.model.OperationProgress
import com.gabrielifrim.cale.core.domain.model.OperationStatus
import com.gabrielifrim.cale.core.domain.repository.FileOperationsRepository
import com.gabrielifrim.cale.core.fs.OperationServiceController
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Service de premier plan (dataSync) pour les opérations fichiers longues :
 * - affiche la progression temps réel avec action Annuler ;
 * - implémente onTimeout() (Android 15–17) pour s'arrêter proprement avant le quota 6 h.
 */
@AndroidEntryPoint
class FileOperationService : Service() {

    @Inject
    lateinit var operationsRepository: FileOperationsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            operationsRepository.cancelActiveOperation()
            stopCleanly()
            return START_NOT_STICKY
        }

        val initial = operationsRepository.activeOperation.value
        val notification = buildNotification(initial)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }

        if (observerJob == null) {
            observerJob = scope.launch {
                operationsRepository.activeOperation.collect { op ->
                    if (op == null || (op.status != OperationStatus.RUNNING && op.status != OperationStatus.WAITING_CONFLICT)) {
                        stopCleanly()
                    } else {
                        val nm = getSystemService(NotificationManager::class.java)
                        nm?.notify(NOTIFICATION_ID, buildNotification(op))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Exigence Android 15+ : interrompre proprement le transfert avant le crash système.
        operationsRepository.cancelActiveOperation()
        stopCleanly()
    }

    override fun onDestroy() {
        observerJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun stopCleanly() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // stopSelf(startId) avec l'identifiant du premier démarrage ne stoppait plus rien dès la 2e opération.
        stopSelf()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_ops_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_ops_desc)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(op: OperationProgress?): Notification {
        val title = when (op?.type) {
            FileOpType.COPY -> getString(R.string.notif_op_copy)
            FileOpType.MOVE -> getString(R.string.notif_op_move)
            FileOpType.TRASH -> getString(R.string.notif_op_trash)
            FileOpType.RESTORE -> getString(R.string.notif_op_restore)
            FileOpType.DELETE_PERMANENT -> getString(R.string.notif_op_delete)
            FileOpType.ZIP -> getString(R.string.notif_op_zip)
            FileOpType.UNZIP -> getString(R.string.notif_op_unzip)
            null -> getString(R.string.notif_op_generic)
        }
        val text = op?.currentFileName?.takeIf { it.isNotBlank() } ?: getString(R.string.notif_op_preparing)

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FileOperationService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val progress = ((op?.fraction ?: 0f) * 100f).toInt().coerceIn(0, 100)
        val indeterminate = op == null || (op.totalBytes <= 0L && op.totalFiles <= 0)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .addAction(0, getString(R.string.notif_op_cancel), cancelIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "cale_file_operations"
        private const val NOTIFICATION_ID = 2040
        private const val ACTION_CANCEL = "com.gabrielifrim.cale.action.CANCEL_OP"
    }
}

@Singleton
class AndroidOperationServiceController @Inject constructor(
    @ApplicationContext private val context: Context,
) : OperationServiceController {

    override fun ensureStarted() {
        runCatching {
            ContextCompat.startForegroundService(
                context,
                Intent(context, FileOperationService::class.java),
            )
        }
    }

    override fun stopIfIdle() {
        // FileOperationService s'arrête lui-même dès que activeOperation sort de RUNNING.
    }
}
