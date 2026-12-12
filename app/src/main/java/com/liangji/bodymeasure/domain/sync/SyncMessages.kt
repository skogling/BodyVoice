package com.liangji.bodymeasure.domain.sync

object SyncMessages {
    fun of(result: SyncResult): String = when (result) {
        is SyncResult.Pulled -> if (result.metricsAdded == 0 && result.measurementsAdded == 0) {
            "云端还没有新内容"
        } else {
            "已从云端读到 ${result.measurementsAdded} 条记录"
        }

        SyncResult.Pushed -> "已把最新数据存到云端"
        is SyncResult.Failed -> result.message
    }

    fun of(activity: SyncActivity): String = when (activity) {
        SyncActivity.Idle -> ""
        is SyncActivity.Running -> if (activity.direction == SyncDirection.PULL) "正在读取云端…" else "正在上传…"
        is SyncActivity.Finished -> activity.message
    }
}
