package com.reprodutorlivre.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Troca o ícone do app na tela inicial usando "activity-alias" (0 = oficial, 1 = preto, 2 = branco). */
object AppIcon {
    private val aliases = listOf("IconOfficial", "IconBlack", "IconWhite")

    private fun component(ctx: Context, index: Int) =
        ComponentName(ctx.packageName, "com.reprodutorlivre.app.${aliases[index]}")

    fun current(ctx: Context): Int {
        val pm = ctx.packageManager
        for (i in 1..2) {
            if (pm.getComponentEnabledSetting(component(ctx, i)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return i
        }
        return 0
    }

    fun set(ctx: Context, index: Int) {
        val pm = ctx.packageManager
        // Ativa o novo primeiro, para nunca ficar sem ícone de abertura
        pm.setComponentEnabledSetting(
            component(ctx, index), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
        )
        for (i in aliases.indices) {
            if (i != index) {
                pm.setComponentEnabledSetting(
                    component(ctx, i), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
                )
            }
        }
    }
}
