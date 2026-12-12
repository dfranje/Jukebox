package hr.thestala.jukebox.shared

import org.junit.Assert.assertEquals
import org.junit.Test

/** version.json točno kakav ga piše korak "version.json" u .github/workflows/build.yml. */
class ReleaseInfoTest {
    private val ciJson = """
        {"versionCode": 25, "versionName": "1.0.25", "commit": "abcdef1", "apks": {"hr.thestala.jukebox": {"file": "jukebox.apk", "sha256": "57bdd7ff47bedcd2316e8381a453d7b122fde2273e1734085cc2816174513eaa", "size": 15406503}, "hr.thestala.jukebox.tablet": {"file": "jukebox-tablet.apk", "sha256": "9938500a022c9a2ca38dab4f7c62b2e7333c0d7fba19b3af98d817d926f7136a", "size": 12421454}}}
    """.trimIndent()

    @Test
    fun parsesCiVersionJson() {
        val info = ReleaseInfo.parse(ciJson)
        assertEquals(25, info.versionCode)
        assertEquals("1.0.25", info.versionName)
        assertEquals("jukebox.apk", info.apks["hr.thestala.jukebox"]?.file)
        assertEquals("jukebox-tablet.apk", info.apks["hr.thestala.jukebox.tablet"]?.file)
        assertEquals(15406503L, info.apks["hr.thestala.jukebox"]?.size)
        assertEquals(64, info.apks["hr.thestala.jukebox.tablet"]?.sha256?.length)
    }

    @Test
    fun ignoresUnknownFields() {
        val info = ReleaseInfo.parse("""{"versionCode": 3, "noviPodatak": true, "apks": {}}""")
        assertEquals(3, info.versionCode)
        assertEquals(0, info.apks.size)
    }
}
