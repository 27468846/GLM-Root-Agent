package com.example.glmrootagent.core.schedule

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.glmrootagent.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object ScheduleNotifier {

    private const val CHANNEL_ID = "agent_schedules"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "定时任务", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "后台定时任务跑完后的结果通知"
            }
        )
    }

    fun show(context: Context, schedule: Schedule, ok: Boolean, body: String) {
        ensureChannel(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pending = PendingIntent.getActivity(context, schedule.id.hashCode(), intent, flags)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle((if (ok) "✅ " else "⚠️ ") + schedule.title)
            .setContentText(body.lineSequence().firstOrNull().orEmpty().take(80))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(1500)))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(schedule.id.hashCode(), notification) }
    }
}

class ScheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ScheduleScheduler.EXTRA_ID) ?: return
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = ScheduleStore(appContext)
                val schedule = store.byId(id) ?: return@launch
                if (!schedule.enabled) return@launch
                val result = HeadlessAgent.run(appContext, schedule.prompt)
                val ok = result.isSuccess
                val text = result.getOrElse { it.message ?: "运行失败" }
                store.markRun(id, ok, text)
                ScheduleNotifier.show(appContext, schedule, ok, text)
                store.byId(id)?.let { ScheduleScheduler.schedule(appContext, it) }
            } finally {
                pending.finish()
            }
        }
    }
}

/** 重启后把闹钟重新挂上（AlarmManager 的闹钟不会跨重启保留）。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            ScheduleScheduler.rescheduleAll(context.applicationContext)
        }
    }
}