package hr.thestala.jukebox.shared

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Aplikacija kao početni zaslon (launcher) — zajedničko boxu i tabletu: je li početni
 * zaslon, odabir početnog zaslona i otvaranje ostalih aplikacija i postavki uređaja.
 * Manifest mora imati <queries> za MAIN/LAUNCHER, MAIN/HOME i android.settings.SETTINGS.
 */
object Launcher {

    data class AppEntry(val pkg: String, val label: String, val icon: Drawable?, val intent: Intent)

    // ------------------------------------------------------------------ početni zaslon
    fun isDefaultHome(ctx: Context): Boolean {
        // Android 10+: tko drži ulogu HOME (resolveActivity zbog vidljivosti paketa
        // na Androidu 11+ ne vidi uvijek druge launchere pa bi krivo javio "da")
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = runCatching { ctx.getSystemService(RoleManager::class.java) }.getOrNull()
            if (rm != null && runCatching { rm.isRoleAvailable(RoleManager.ROLE_HOME) }.getOrDefault(false)) {
                return runCatching { rm.isRoleHeld(RoleManager.ROLE_HOME) }.getOrDefault(false)
            }
        }
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val r = runCatching { ctx.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
        return r?.activityInfo?.packageName == ctx.packageName
    }

    /**
     * Sistemski dijalog za odabir početnog zaslona (Android 10+), ili null ako ga nema
     * ili je aplikacija već početni zaslon.
     */
    fun homeRoleIntent(ctx: Context): Intent? {
        if (Build.VERSION.SDK_INT < 29) return null
        val rm = runCatching { ctx.getSystemService(RoleManager::class.java) }.getOrNull() ?: return null
        return runCatching {
            if (rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) rm.createRequestRoleIntent(RoleManager.ROLE_HOME)
            else null
        }.getOrNull()
    }

    /** Postavke u kojima se bira početni zaslon (ne postoje na svakom uređaju, pa redom zamjene). */
    fun openHomeSettings(ctx: Context): Boolean =
        open(ctx, Intent(Settings.ACTION_HOME_SETTINGS)) ||
            (Build.VERSION.SDK_INT >= 24 && open(ctx, Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))) ||
            open(ctx, Intent(Settings.ACTION_SETTINGS))

    // ------------------------------------------------------------------ ostale aplikacije
    @Suppress("DEPRECATION")
    fun launchableApps(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val out = LinkedHashMap<String, AppEntry>()
        for (cat in listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)) {
            val q = Intent(Intent.ACTION_MAIN).addCategory(cat)
            val list = runCatching { pm.queryIntentActivities(q, 0) }.getOrDefault(emptyList())
            for (ri in list) {
                val ai = ri.activityInfo ?: continue
                if (ai.packageName == ctx.packageName || ai.packageName in out) continue
                val intent = Intent(Intent.ACTION_MAIN)
                    .addCategory(cat)
                    .setClassName(ai.packageName, ai.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                out[ai.packageName] = AppEntry(
                    ai.packageName,
                    runCatching { ri.loadLabel(pm).toString() }.getOrDefault(ai.packageName),
                    runCatching { ri.loadIcon(pm) }.getOrNull(),
                    intent,
                )
            }
        }
        return out.values.sortedBy { it.label.lowercase() }
    }

    /**
     * Sve što se može otvoriti iz izbornika aplikacija: obične i TV aplikacije, aplikacije
     * za postavke (na boxovima često nisu među aplikacijama) i drugi početni zasloni.
     */
    fun drawerApps(ctx: Context): List<AppEntry> {
        val out = LinkedHashMap<String, AppEntry>()
        for (e in launchableApps(ctx) + settingsApps(ctx) + otherHomes(ctx)) out.putIfAbsent(e.pkg, e)
        return out.values.sortedBy { it.label.lowercase() }
    }

    /** Aplikacije koje otvaraju postavke uređaja (npr. Android postavke i TV postavke). */
    @Suppress("DEPRECATION")
    fun settingsApps(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val list = runCatching { pm.queryIntentActivities(Intent(Settings.ACTION_SETTINGS), 0) }.getOrDefault(emptyList())
        return list.mapNotNull { ri ->
            val ai = ri.activityInfo ?: return@mapNotNull null
            if (ai.packageName == ctx.packageName) return@mapNotNull null
            AppEntry(
                ai.packageName,
                runCatching { ri.loadLabel(pm).toString() }.getOrDefault("Postavke"),
                runCatching { ri.loadIcon(pm) }.getOrNull(),
                Intent(Settings.ACTION_SETTINGS).setClassName(ai.packageName, ai.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.distinctBy { it.pkg }
    }

    /**
     * Drugi početni zasloni (npr. originalni launcher uređaja sa svim aplikacijama),
     * bez ove aplikacije i bez pomoćnog zaslona koji Android prikazuje dok se pali.
     */
    @Suppress("DEPRECATION")
    fun otherHomes(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val list = runCatching { pm.queryIntentActivities(q, 0) }.getOrDefault(emptyList())
        return list.mapNotNull { ri ->
            val ai = ri.activityInfo ?: return@mapNotNull null
            if (ai.packageName == ctx.packageName || ai.name.contains("FallbackHome")) return@mapNotNull null
            if (ai.packageName in SETTINGS_PACKAGES) return@mapNotNull null
            AppEntry(
                ai.packageName,
                runCatching { ri.loadLabel(pm).toString() }.getOrDefault(ai.packageName),
                runCatching { ri.loadIcon(pm) }.getOrNull(),
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setClassName(ai.packageName, ai.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.distinctBy { it.pkg }
    }

    private val SETTINGS_PACKAGES = setOf("com.android.settings", "com.android.tv.settings")

    /** Postavke uređaja; ako ih Android ne otvori izravno, pokušaj poznate aplikacije za postavke. */
    fun openDeviceSettings(ctx: Context): Boolean {
        if (open(ctx, Intent(Settings.ACTION_SETTINGS))) return true
        val pm = ctx.packageManager
        for (pkg in listOf("com.android.tv.settings", "com.android.settings")) {
            val i = runCatching { pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (i != null && open(ctx, i)) return true
        }
        return false
    }

    /** Podaci o aplikaciji (zaustavi, obriši podatke, deinstaliraj). */
    fun openAppInfo(ctx: Context, pkg: String): Boolean =
        open(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)))

    /** Određene postavke (Wi-Fi, Bluetooth…), a ako ih nema, glavne postavke. */
    fun openSettings(ctx: Context, action: String) {
        if (!open(ctx, Intent(action))) open(ctx, Intent(Settings.ACTION_SETTINGS))
    }

    fun open(ctx: Context, intent: Intent): Boolean = try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}
