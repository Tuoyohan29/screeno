package ci.socaf.screeno

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Lecteur MJPEG écrit à la main : multipart/x-mixed-replace, chaque partie = image/jpeg + Content-Length. */
class FluxMjpeg(
    private val pcDepart: Pc,
    private val cle: String,
    private val port: Int,
    private val ecouteur: Ecouteur,
) {
    interface Ecouteur {
        /** Une nouvelle image est prête (appelé sur le thread principal). */
        fun surImage(image: Bitmap)
        /** Texte d'état (« En direct », « Reconnexion… »), thread principal ; `essai` = nombre de coupures depuis la dernière image reçue. */
        fun surEtat(texte: String, enDirect: Boolean, essai: Int)
        /** Le PC a refusé la clé (401). */
        fun surCleRefusee()
        /** Le PC a changé d'adresse après une reconnexion. */
        fun surNouvelleAdresse(pc: Pc)
    }

    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var actif = false
    @Volatile private var connexion: HttpURLConnection? = null
    private var fil: Thread? = null

    fun demarrer() {
        if (actif) return
        actif = true
        fil = Thread({ boucle() }, "screeno-flux").also { it.isDaemon = true; it.start() }
    }

    fun arreter() {
        actif = false
        try { connexion?.disconnect() } catch (_: Exception) {}
        fil?.interrupt()
    }

    private fun etat(t: String, direct: Boolean, essai: Int) { ui.post { if (actif) ecouteur.surEtat(t, direct, essai) } }

    private fun boucle() {
        var pc = pcDepart
        var echecs = 0
        // Trois images alternées : on réutilise la mémoire au lieu d'en allouer une par image.
        val anneau = arrayOfNulls<Bitmap>(3)
        var indice = 0
        while (actif) {
            try {
                etat(if (echecs == 0) "Connexion à ${pc.nom}…" else "Reconnexion à ${pc.nom}…", false, echecs)
                val c = URL("http://${pc.ip}:${pc.port}/flux").openConnection() as HttpURLConnection
                connexion = c
                c.connectTimeout = 2500
                c.readTimeout = 6000          // le PC envoie ~7 images/s : 6 s de silence = câble débranché
                c.useCaches = false
                c.setRequestProperty("Authorization", "Bearer $cle")
                val code = c.responseCode
                if (code == 401) {
                    actif = false
                    ui.post { ecouteur.surCleRefusee() }
                    return
                }
                if (code != 200) throw IOException("HTTP $code")
                val entree = BufferedInputStream(c.inputStream, 1 shl 16)
                var tampon = ByteArray(1 shl 18)
                var premiere = true
                while (actif) {
                    val n = lireEntete(entree)
                    if (n <= 0) continue
                    if (n > 40_000_000) throw IOException("image trop grande")
                    if (tampon.size < n) tampon = ByteArray(n + (n shr 2))
                    lireTout(entree, tampon, n)
                    val image = decoder(tampon, n, anneau[indice])
                    if (image != null) {
                        anneau[indice] = image
                        val a = image
                        indice = (indice + 1) % anneau.size
                        ui.post { if (actif) ecouteur.surImage(a) }
                        if (premiere) { premiere = false; echecs = 0; etat("En direct", true, 0) }
                    }
                }
            } catch (e: Exception) {
                if (!actif) return
                echecs++
            } finally {
                try { connexion?.disconnect() } catch (_: Exception) {}
            }
            if (!actif) return
            etat("Reconnexion à ${pc.nom}…", false, echecs)
            // Câble rebranché : l'adresse du PC change souvent. Après quelques échecs, on le cherche de nouveau.
            if (echecs >= 2) {
                val trouves = Reseau.chercher(port)
                val nouveau = trouves.firstOrNull { it.nom == pc.nom } ?: trouves.firstOrNull()
                if (nouveau != null && nouveau.adresse != pc.adresse) {
                    pc = nouveau
                    ui.post { if (actif) ecouteur.surNouvelleAdresse(nouveau) }
                }
            }
            try { Thread.sleep(1200) } catch (_: InterruptedException) { return }
        }
    }

    private fun decoder(octets: ByteArray, n: Int, reutilisable: Bitmap?): Bitmap? {
        val o = BitmapFactory.Options()
        if (reutilisable != null && !reutilisable.isRecycled) {
            o.inMutable = true
            o.inBitmap = reutilisable
        }
        return try {
            BitmapFactory.decodeByteArray(octets, 0, n, o)
        } catch (_: IllegalArgumentException) {
            // Taille différente (résolution du PC changée) : on décode dans une nouvelle image.
            BitmapFactory.decodeByteArray(octets, 0, n)
        }
    }

    /** Lit jusqu'à la fin des en-têtes de la partie suivante et renvoie son Content-Length (0 si rien d'utile). */
    private fun lireEntete(entree: InputStream): Int {
        var longueur = 0
        var lignesLues = 0
        while (true) {
            val ligne = lireLigne(entree) ?: throw IOException("flux terminé")
            if (ligne.isEmpty()) {
                if (longueur > 0) return longueur
                if (++lignesLues > 50) throw IOException("flux illisible")
                continue
            }
            lignesLues++
            if (lignesLues > 50) throw IOException("flux illisible")
            val i = ligne.indexOf(':')
            if (i > 0 && ligne.substring(0, i).trim().equals("Content-Length", ignoreCase = true)) {
                longueur = ligne.substring(i + 1).trim().toIntOrNull() ?: 0
            }
        }
    }

    private fun lireLigne(entree: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = entree.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 500) throw IOException("ligne trop longue")
            sb.append(b.toChar())
        }
    }

    private fun lireTout(entree: InputStream, dest: ByteArray, n: Int) {
        var lu = 0
        while (lu < n) {
            val r = entree.read(dest, lu, n - lu)
            if (r < 0) throw IOException("flux coupé")
            lu += r
        }
    }
}
