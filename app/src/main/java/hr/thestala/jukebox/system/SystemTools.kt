package hr.thestala.jukebox.system

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings

/**
 * Jukebox kao početni zaslon (launcher) Android boxa i kao sistemska aplikacija.
 */
object SystemTools {

    const val MODULE_ID = "jukebox-system"
    private const val PRIVAPP_XML = "privapp-permissions-hr.thestala.jukebox.xml"

    /** Povlaštene ovlasti iz manifesta — sve MORAJU biti na popisu, inače se box s povlaštenom aplikacijom ne pokrene. */
    val PRIVILEGED_PERMISSIONS = listOf(
        "android.permission.BLUETOOTH_PRIVILEGED",
        "android.permission.MODIFY_PHONE_STATE",
    )

    fun privappXml(pkg: String): String = buildString {
        appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        appendLine("<permissions>")
        appendLine("""    <privapp-permissions package="$pkg">""")
        for (p in PRIVILEGED_PERMISSIONS) appendLine("""        <permission name="$p"/>""")
        appendLine("    </privapp-permissions>")
        // sistemska aplikacija s ovim smije zvati skrivene Bluetooth API-je (connect, setConnectionPolicy)
        appendLine("""    <hidden-api-whitelisted-app package="$pkg"/>""")
        appendLine("</permissions>")
    }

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

    /** Postavi Jukebox kao početni zaslon preko roota (bez pitanja). Vraća je li uspjelo. */
    suspend fun setHomeWithRoot(ctx: Context): Boolean {
        if (!Root.available()) return false
        val pkg = ctx.packageName
        val comp = "$pkg/$pkg.MainActivity"
        val script = buildString {
            if (Build.VERSION.SDK_INT >= 29) {
                appendLine("cmd role add-role-holder --user 0 android.app.role.HOME $pkg 2>/dev/null || cmd role add-role-holder android.app.role.HOME $pkg 2>/dev/null")
            }
            appendLine("cmd package set-home-activity --user 0 $comp 2>/dev/null || pm set-home-activity $comp 2>/dev/null")
        }
        Root.run(script)
        return isDefaultHome(ctx)
    }

    fun openHomeSettings(ctx: Context) {
        if (!open(ctx, Intent(Settings.ACTION_HOME_SETTINGS))) open(ctx, Intent(Settings.ACTION_SETTINGS))
    }

    // ------------------------------------------------------------------ ostale aplikacije
    data class AppEntry(val pkg: String, val label: String, val icon: Drawable?, val intent: Intent)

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

    /** Aplikacije koje otvaraju postavke boxa (npr. Android postavke i TV postavke). */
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
     * Drugi početni zasloni na boxu (npr. originalni launcher boxa sa svim aplikacijama),
     * bez Jukeboxa i bez pomoćnog zaslona koji Android prikazuje dok se pali.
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

    /** Postavke boxa; ako ih Android ne otvori izravno, pokušaj poznate aplikacije za postavke. */
    fun openBoxSettings(ctx: Context): Boolean {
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
        open(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", pkg, null)))

    fun open(ctx: Context, intent: Intent): Boolean = try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    fun openSettings(ctx: Context, action: String) {
        if (!open(ctx, Intent(action))) open(ctx, Intent(Settings.ACTION_SETTINGS))
    }

    suspend fun reboot(): Root.Result = Root.run("svc power reboot || reboot")

    // ------------------------------------------------------------------ sistemska aplikacija
    fun isSystemApp(ctx: Context): Boolean =
        (ctx.applicationInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0

    fun hasPrivilegedBluetooth(ctx: Context): Boolean =
        ctx.checkSelfPermission("android.permission.BLUETOOTH_PRIVILEGED") == PackageManager.PERMISSION_GRANTED

    /**
     * Instalacija kao sistemske (priv-app) aplikacije preko Magisk/KernelSU modula.
     * Modul je "bez sustava" (systemless): ne mijenja /system i lako se ukloni u Magisku.
     * Redoslijed je važan: prvo popis ovlasti, pa tek onda APK — priv-app bez popisa
     * na nekim Androidima zaustavi pokretanje sustava.
     */
    suspend fun installAsSystemModule(ctx: Context): Result<String> {
        if (!Root.available()) return Result.failure(Exception("Box nema root (su nije pronađen)."))
        val probe = Root.run("[ -d /data/adb/modules ] && echo HAS_MODULES")
        if (!probe.out.contains("HAS_MODULES")) {
            return Result.failure(
                Exception(
                    if (probe.ok || probe.out.isNotBlank()) "Magisk/KernelSU nije pronađen — za drugi root vidi ručne upute u README."
                    else "Root nije odobren: ${probe.out.trim().take(120)}",
                ),
            )
        }
        val pkg = ctx.packageName
        val apk = ctx.applicationInfo.sourceDir
        val m = "/data/adb/modules/$MODULE_ID"
        val xml = privappXml(pkg)
        val prop = listOf(
            "id=$MODULE_ID",
            "name=Jukebox (sistemska aplikacija)",
            "version=1.0",
            "versionCode=1",
            "author=Jukebox",
            "description=Jukebox kao povlaštena sistemska aplikacija (Bluetooth pojačalo, početni zaslon).",
        ).joinToString("\n")
        val runtimePerms = buildList {
            if (Build.VERSION.SDK_INT >= 31) {
                add("android.permission.BLUETOOTH_CONNECT"); add("android.permission.BLUETOOTH_SCAN")
            } else add("android.permission.ACCESS_FINE_LOCATION")
        }
        val script = """
            M=$m
            fail() { rm -rf ${'$'}M; echo "JUKEBOX_FAIL ${'$'}1"; exit 1; }
            rm -rf ${'$'}M
            mkdir -p ${'$'}M/system/priv-app/Jukebox ${'$'}M/system/etc/permissions || fail mkdir
            echo ${Root.quote(xml)} > ${'$'}M/system/etc/permissions/$PRIVAPP_XML || fail xml
            [ -s ${'$'}M/system/etc/permissions/$PRIVAPP_XML ] || fail xml
            cp -f ${Root.quote(apk)} ${'$'}M/system/priv-app/Jukebox/Jukebox.apk || fail apk
            [ -s ${'$'}M/system/priv-app/Jukebox/Jukebox.apk ] || fail apk
            echo ${Root.quote(prop)} > ${'$'}M/module.prop || fail prop
            chmod 0755 ${'$'}M ${'$'}M/system ${'$'}M/system/priv-app ${'$'}M/system/priv-app/Jukebox ${'$'}M/system/etc ${'$'}M/system/etc/permissions
            chmod 0644 ${'$'}M/module.prop ${'$'}M/system/priv-app/Jukebox/Jukebox.apk ${'$'}M/system/etc/permissions/$PRIVAPP_XML
            chcon -R u:object_r:system_file:s0 ${'$'}M/system 2>/dev/null
            ${runtimePerms.joinToString("\n") { "pm grant $pkg $it 2>/dev/null" }}
            echo JUKEBOX_OK
        """.trimIndent()
        val r = Root.run(script, timeoutMs = 60_000)
        return if (r.out.contains("JUKEBOX_OK")) {
            Result.success("Jukebox je pripremljen kao sistemska aplikacija. Ponovno pokreni box da bi se primijenilo.")
        } else {
            Result.failure(Exception("Instalacija nije uspjela: " + r.out.trim().takeLast(200)))
        }
    }

    /** Je li Magisk modul već instaliran (čeka ponovno pokretanje ili je aktivan). */
    suspend fun moduleInstalled(): Boolean =
        Root.run("[ -f /data/adb/modules/$MODULE_ID/module.prop ] && echo YES").out.contains("YES")

    suspend fun removeModule(): Boolean =
        Root.run("touch /data/adb/modules/$MODULE_ID/remove && echo OK").out.contains("OK")
}
