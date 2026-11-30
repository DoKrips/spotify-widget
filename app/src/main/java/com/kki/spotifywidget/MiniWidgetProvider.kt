package com.kki.spotifywidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle

/** 소형 위젯(1×1, 2×1). 잠금화면 위젯을 지원하는 런처에서도 쓸 수 있다. */
class MiniWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = WidgetRenderer.updateAll(ctx)
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, newOptions: Bundle) =
        WidgetRenderer.updateAll(ctx)
}
