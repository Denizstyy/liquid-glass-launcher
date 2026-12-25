package com.liquidglass.tini

import kotlin.random.Random

/**
 * Well-known Turkish jokes. A model this small cannot make one up: what it writes has no point and
 * is sometimes unkind. Every joke is told once before any comes back.
 */
class Jokes(private val random: Random = Random.Default) {
    private val left = ArrayList<String>()
    private var last: String? = null
    private var telling = false

    /** A joke when [folded] asks for one, or for another right after one; null otherwise. Called for every message. */
    fun answer(folded: String): String? {
        val wanted = ASKS.containsMatchIn(folded) && !ABOUT.containsMatchIn(folded) || telling && AGAIN.matches(folded)
        telling = wanted
        if (!wanted) return null
        if (left.isEmpty()) left += ALL.filter { it != last }
        return left.removeAt(random.nextInt(left.size)).also { last = it }
    }

    companion object {
        private val ASKS = Regex(
            "\\b(fikra|espri|saka)(lar)?( daha)? (anlat|soyle|yap|patlat)|\\bkomik (bir )?sey(ler)? (anlat|soyle)|\\b(beni guldur|guldur beni|guldursene)",
        )
        /** A joke on a subject of the user's own is left to the model. */
        private val ABOUT = Regex("hakkinda|ilgili|uzerine|icinde|gecen|neden|nasil")
        private val AGAIN = Regex("(bir|bi)?( tane)? ?(daha|baska|baskasi)( bir)?( tane)?( daha)?( (anlat|soyle|var mi))?( misin)?")

        internal val ALL = listOf(
            "Adam doktora gitmiş: \"Doktor bey, nereme dokunsam acıyor.\" Doktor bakmış: \"Bir yeriniz yok, parmağınız kırık.\" 😄",
            "Öğrenci sormuş: \"Öğretmenim, yapmadığım bir şey için bana kızar mısınız?\" \"Olur mu öyle şey, kızmam.\" \"İyi o zaman: ödevimi yapmadım.\" 😅",
            "Nasreddin Hoca'ya sormuşlar: \"Dünyanın ortası neresi?\" \"Eşeğimin bastığı yer,\" demiş. \"Olur mu Hocam?\" \"İnanmayan ölçsün!\" 😄",
            "Hoca göle maya çalıyormuş. \"Hocam, göl hiç maya tutar mı?\" demişler. \"Ya tutarsa?\" 😄",
            "Hoca eşeğini kaybetmiş, hem arıyor hem şükrediyormuş. \"Neden şükrediyorsun?\" demişler. \"Üstünde ben yoktum,\" demiş, \"yoksa ben de kaybolacaktım!\" 😄",
            "Komşusu Hoca'dan çamaşır ipini istemiş. \"Veremem,\" demiş Hoca, \"üstüne un serdik.\" \"İpe un serilir mi Hocam?\" \"Vermeye gönlün olmayınca serilir.\" 😄",
            "Otoyolda giderken radyodan anons duymuş: \"Dikkat, bir araç ters yönde ilerliyor!\" Adam söylenmiş: \"Ne biri yahu, hepsi, hepsi!\" 🚗",
            "\"Garson, çorbamda sinek var!\" \"Merak etmeyin efendim, ekmekteki örümcek onu birazdan yakalar.\" 🕷️",
            "Adam eczaneye girmiş: \"Saçlarım dökülüyor, tutacak bir şey var mı?\" Eczacı bir kutu uzatmış: \"Buyurun, içinde saklarsınız.\" 😄",
            "Adam dükkâna girmiş: \"Bana bir gözlük lazım.\" \"Belli oluyor beyefendi,\" demişler, \"burası fırın.\" 🤓",
            "Bilgisayar neden üşümüş? Pencereleri açık kalmış. 🥶",
            "Hangi bağda üzüm yetişmez? Ayakkabı bağında. 👟",
        )
    }
}
