package hr.thestala.jukebox.data

/**
 * Domaća scena: izabrani ex-YU izvođači po kategorijama.
 *
 * YouTube nema ljestvice za Hrvatsku, BiH, Sloveniju, Crnu Goru ni Makedoniju
 * (za te države tiho vrati globalnu — Indija, Latinska Amerika …), pa se za
 * "Popularno" koristi ljestvica Srbije, a uz nju ovaj popis.
 *
 * ID-jevi kanala provjereni su na YouTube Musicu (.github/scripts/yt-probe.js);
 * slike se dohvaćaju pretragom po imenu i pamte na boxu.
 */
data class CuratedArtist(val name: String, val browseId: String, val query: String = name)

data class CuratedGroup(val key: String, val title: String, val artists: List<CuratedArtist>)

object ExYu {
    /** države bez YouTube ljestvice (i Srbija) -> koristi se ljestvica Srbije */
    val REGION = setOf("HR", "BA", "SI", "ME", "MK", "RS")
    const val REGION_CHART = "RS"

    private fun a(name: String, id: String, query: String = name) = CuratedArtist(name, id, query)

    val groups = listOf(
        CuratedGroup(
            "pop", "Pop i zabavna",
            listOf(
                a("Tony Cetinski", "UCKPuytyyw5aKbsm7Y4nsPOA"),
                a("Gibonni", "UCDi-GlvXbFpNWfa-gmiL8ow"),
                a("Oliver Dragojević", "UC5-XJY6FnilAH9K6TQXIYuQ"),
                a("Severina", "UCKj_P6mZOm5BKOnIQLT49XQ"),
                a("Jelena Rozga", "UCOLUh6L2DK9FXjF99Ygh6jw"),
                a("Nina Badrić", "UCBVdTIf81h8jGpGp8pIC-Kg"),
                a("Doris Dragović", "UCiCZBngixPx-qEvBZtJhhtA"),
                a("Petar Grašo", "UC4W9cycWnRbL-Oc6pxfY25g"),
                a("Mišo Kovač", "UCChcbGu96Xxloc0N28m_2Zw"),
                a("Magazin", "UC-BY_qqlwDZwWSj8eA4iXwg"),
                a("Colonia", "UCXrX5chFE2bl71gIodct6yA"),
                a("Neno Belan", "UC7N-JtUDh_G0MTKhp4pTQNA"),
                a("Dino Merlin", "UCd4gOTuZE9-EgcTqVkaMFlg"),
                a("Zdravko Čolić", "UCP3P58xIb1C2w7dB4W3o7AQ"),
                a("Željko Joksimović", "UCUF5hXuxHzXbA_0_CPHWTcQ"),
                a("Toše Proeski", "UC-2z1gKefdZlfzgnNlwZaxw"),
                a("Hari Mata Hari", "UCbRMdpRAKDgaPgErCQxaawQ"),
                a("Željko Bebek", "UCWRaJwHnd7e6AP8YcHZUXeg"),
            ),
        ),
        CuratedGroup(
            "rock", "Rock",
            listOf(
                a("Prljavo kazalište", "UCaBQuolxZMPfgDaaoBJy5vQ"),
                a("Parni valjak", "UC30hhXUteJE8bfmlTpeanRA"),
                a("Hladno pivo", "UCwXb-XaXQac3erVhq_1xMgw"),
                a("Opća opasnost", "UC-Wnpvlwd1ILqZDmjBiwJwg"),
                a("Psihomodo pop", "UCy6sEKp51GgAPvPS0xrxeDw"),
                a("Let 3", "UCh7m585RRUIEE5BhJ_Rrv0g"),
                a("Azra", "UCcrG_wLzVcV-NEs6RGVu0WQ"),
                a("Bijelo dugme", "UCu8sKJYCRf1nCBoOgVQj0kQ"),
                a("Riblja čorba", "UCv1wojnYgoUu7yTAkmeRt3A"),
                a("Crvena jabuka", "UCsNH8wD_AZXHnOlLKsV6KsQ"),
                a("Zabranjeno pušenje", "UCoXXaIm866YDQIk3xahClGg"),
                a("Divlje jagode", "UCNsjkermV0c091yg4fiZqkA"),
                a("Električni orgazam", "UCA3H0oGhWunrvknv67iMW3A"),
                a("Plavi orkestar", "UCWUzVYNGiA9DuESTQHjIREA"),
                a("Bajaga i Instruktori", "UC2a1Pn_LzoTX0nuU5-q86hQ"),
                a("Daleka obala", "UCqXC7yoP5Fq7eOCFwDVIP5g"),
                a("Galija", "UCoJTISw5qgQ877ukaBPyHOA"),
                a("Leb i sol", "UC_DXBOs3hR_TcY_Thh3lH8A"),
            ),
        ),
        CuratedGroup(
            "narodna", "Narodna i sevdah",
            listOf(
                a("Halid Bešlić", "UCkXocD-jX07ucIfUaAhIyMA"),
                a("Šaban Šaulić", "UCF3G-kuohLpN8aCIaF3aGIg"),
                a("Lepa Brena", "UCYqqlBK3eRorpKw-7XtGZPA"),
                a("Mile Kitić", "UCMpO4K6ASOA0mWJkoJkRYUA"),
                a("Saša Matić", "UCfrHwN2RQQXJy26HydAZuEQ"),
                a("Hanka Paldum", "UCVL9NupvoPTJAMsEzdfFk9g"),
                a("Dragana Mirković", "UCcL1b1eiJXOOorj1wEtXhfw"),
                a("Aca Lukas", "UCkoxnw_S4e22MLaLGLiansA"),
                a("Šemsa Suljaković", "UCScHxfL2t1-6_sgbpK6wZgA"),
                a("Sinan Sakić", "UCIighW3gDIHQ_zgrGFGHyRg"),
                a("Halid Muslimović", "UC7uoltnMUdBgT_4hycl13Yg"),
                a("Seka Aleksić", "UC4MTFgTQAqMQostGm0ijV1Q"),
                a("Haris Džinović", "UCAebcKQHGPokuKTJW9SvJiw"),
                a("Dženan Lončarević", "UC0Ww3tBcU0X0O1VG3nqKlzw"),
                a("Indira Radić", "UCThGZyqlBYdymXLzqv2VlIQ"),
                a("Toma Zdravković", "UCcbvrT-MQw4fWNWCrPEZ8sQ"),
                a("Zorica Brunclik", "UC3tNO0hHBBTG63AL8LH1fiQ"),
                a("Neda Ukraden", "UCrB9yn2lCEJkYhY0p5DDFGg"),
            ),
        ),
        CuratedGroup(
            "dalmacija", "Dalmacija i tamburica",
            listOf(
                a("Mladen Grdović", "UCUdwVp6OIpODs4mgFIW8TnA"),
                a("Dražen Zečić", "UC7_-EQsviTmPvvkemIIXLfg"),
                a("Goran Karan", "UCFq4SwC5ATfoLEr-6QWgCLw"),
                a("Jasmin Stavros", "UCugU8_hdox285yfs7VJ_Mdw"),
                a("Meri Cetinić", "UClQGBUgNIwKpdgJdkpQ4wyA"),
                a("Vinko Coce", "UCkDh9wvv3WbJebAdwURZ4tQ"),
                a("Tomislav Bralić", "UCjj4l3tr5gTyq9fV3bXCDyA"),
                a("Giuliano", "UCzrltPPEh_m86_CE2X5Refg"),
                a("Tereza Kesovija", "UCO1GnJNs1HBjdE3cFuMJP1g"),
                a("Arsen Dedić", "UCzcq_hOSq88yLekqgpXdxZA"),
                a("Dalmatino", "UCd8Q-X_WSbeJWjGBf3vIGVg"),
                a("Mate Bulić", "UC_WUmqX3TYykUWDneg9K8Lw"),
                a("Miroslav Škoro", "UCFG5WdRZAJ8rdha_08OKz5A"),
                a("Zlatko Pejaković", "UCEpL37x6vJKfq92XToG-lmQ"),
                a("Kićo Slabinac", "UCLBGVKIvtrgmQDumtffdjaA", "Krunoslav Kićo Slabinac"),
                a("Najbolji hrvatski tamburaši", "UCuKtxpNOjaiiMkJSj0w_60A"),
                a("Zlatni dukati", "UCtukDm_OUbmGgtdOnNotw8g"),
                a("Gazde", "UCTGoJigbhfrGW5ZpGYmq9VQ"),
            ),
        ),
        CuratedGroup(
            "nova", "Nova generacija",
            listOf(
                a("Baby Lasagna", "UCjwGocuxnco0gPmqOa2AeNg"),
                a("Grše", "UCboiljFMJZJlw-MFOESk-SA"),
                a("Matija Cvek", "UCtn2KqW5sjkPnyBpHfDk11g"),
                a("Mia Dimšić", "UCswXnb_A3txvBZ3qBvmgDFg"),
                a("Senidah", "UCmBSyM3ScU07ecv8w8dWvIQ"),
                a("Vojko V", "UCoc2Azs3pd8p922rObDqi6A"),
                a("Krankšvester", "UCodEcxp_4c1UJBl5JTX1Ctw"),
                a("Edo Maajka", "UCYxEVlrb9BSRH0scd3MEBrw"),
                a("Jala Brat", "UCiBgpunlajbeuwlpwD0EurQ"),
                a("Buba Corelli", "UCS0QzK63VuLmYBSMH6IcEUA"),
                a("Devito", "UCf-wTPj29_He4WqtatZZefA"),
                a("Breskvica", "UCgtE3nQ0tW0nc6IhuAgmkEQ"),
                a("Coby", "UCwzq6B4k83PxRZjipAVuLzw"),
                a("Relja", "UC1u0Gc2HhMj1xJ1TQ1iSr2g"),
                a("Nikolija", "UCveHuoaIDbtMIsV9FwCpvEw"),
                a("Milica Pavlović", "UCMDB325YxwupmRqbz2dm7Hg"),
                a("Amar Gile", "UC5klWXjqPPUbX-LIm0GngrQ"),
                a("Teodora", "UCFn3CWxJUm9-nvCOyz39UGA"),
            ),
        ),
    )

    fun group(key: String) = groups.firstOrNull { it.key == key }

    /** Izbor ljestvice (Top hitovi, Postavke). "HR" = regija, jer YouTube nema ljestvicu za Hrvatsku. */
    val CHART_CHOICES = listOf(
        "HR" to "Regija (ex-YU)",
        "ZZ" to "Svijet",
        "US" to "SAD",
        "GB" to "UK",
        "DE" to "Njemačka",
        "AT" to "Austrija",
        "IT" to "Italija",
    )

    /** Država čija se ljestvica stvarno učitava. */
    fun chartSource(stored: String): String = if (stored in REGION) REGION_CHART else stored

    /** Je li izbor [code] trenutno odabran (stare postavke "BA", "SI", "RS" … = regija). */
    fun isChartSelected(stored: String, code: String): Boolean = chartSource(stored) == chartSource(code)
}
