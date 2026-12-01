package ci.socaf.screeno

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors

const val PORT_PAR_DEFAUT = 4910

/** Un PC Screeno trouvé sur le câble. */
data class Pc(val ip: String, val port: Int, val nom: String, val appairage: Boolean = false) {
    val adresse get() = "$ip:$port"
}

/** Une carte réseau USB du téléphone (modem USB) : nom, adresse du téléphone, longueur du préfixe. */
data class CarteUsb(val nom: String, val ip: String, val prefixe: Int)

/** Réponse de POST /appairer. */
sealed class ResultatAppairage {
    data class Cle(val cle: String, val nom: String) : ResultatAppairage()
    /** 403 : la fenêtre d'appairage du PC est fermée ; `aide` est le texte du PC à montrer tel quel. */
    data class Refuse(val aide: String) : ResultatAppairage()
    data class Echec(val raison: String) : ResultatAppairage()
}

/** Ce que l'appli garde sur le téléphone : une clé par PC (par nom), plus la dernière adresse. */
class Reglages(context: Context) {
    private val p = context.getSharedPreferences("screeno", Context.MODE_PRIVATE)
    var cle: String
        get() = p.getString("cle", "") ?: ""
        set(v) = p.edit().putString("cle", v).apply()
    var nomPc: String
        get() = p.getString("nom", "") ?: ""
        set(v) = p.edit().putString("nom", v).apply()
    var dernierHote: String
        get() = p.getString("hote", "") ?: ""
        set(v) = p.edit().putString("hote", v).apply()
    var dernierPort: Int
        get() = p.getInt("port", PORT_PAR_DEFAUT)
        set(v) = p.edit().putInt("port", v).apply()

    private fun cles(): JSONObject = try { JSONObject(p.getString("cles", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }

    /** Clé du PC de ce nom. Reprend aussi l'ancienne clé unique (0.1.0) si elle va avec ce PC. */
    fun cleDe(nom: String): String? {
        cles().optString(nom, "").takeIf { it.isNotEmpty() }?.let { return it }
        return if (cle.isNotEmpty() && (nomPc.isEmpty() || nomPc == nom)) cle else null
    }

    fun enregistrer(nom: String, cle: String) {
        p.edit().putString("cles", cles().put(nom, cle).toString()).putString("cle", cle).putString("nom", nom).apply()
    }

    fun oublier(nom: String) {
        val c = cles(); c.remove(nom)
        val e = p.edit().putString("cles", c.toString())
        if (nomPc == nom || nomPc.isEmpty()) e.putString("cle", "")
        e.apply()
    }

    fun aUnAppairage() = cles().length() > 0 || cle.isNotEmpty()

    /** Les 3 étapes du premier lancement ont été vues (ou passées). */
    var introVue: Boolean
        get() = p.getBoolean("intro_vue", false)
        set(v) = p.edit().putBoolean("intro_vue", v).apply()
    /** L'aide des trois gestes a été montrée (1re ouverture de l'écran du PC). */
    var gestesVus: Boolean
        get() = p.getBoolean("gestes_vus", false)
        set(v) = p.edit().putBoolean("gestes_vus", v).apply()
}

object Reseau {
    private val CARTES_USB = Regex("^(rndis|ncm|usb)\\d*$")

    /** Cartes du modem USB (rndis*, ncm*, usb*) qui ont une adresse IPv4. */
    fun cartesUsb(): List<CarteUsb> {
        val res = ArrayList<CarteUsb>()
        try {
            for (ni in NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()) {
                if (!ni.isUp || !CARTES_USB.matches(ni.name)) continue
                for (ia in ni.interfaceAddresses) {
                    val a = ia.address
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        res.add(CarteUsb(ni.name, a.hostAddress ?: continue, ia.networkPrefixLength.toInt()))
                    }
                }
            }
        } catch (_: Exception) {
        }
        return res
    }

    private fun versEntier(ip: String): Long =
        ip.split('.').fold(0L) { acc, s -> (acc shl 8) or (s.toLong() and 0xFF) }

    private fun versTexte(n: Long): String =
        "${(n shr 24) and 0xFF}.${(n shr 16) and 0xFF}.${(n shr 8) and 0xFF}.${n and 0xFF}"

    /** Adresses à essayer sur la carte : tout son réseau (au plus un /24 autour du téléphone). */
    private fun candidats(c: CarteUsb): List<String> {
        val moi = versEntier(c.ip)
        val prefixe = c.prefixe.coerceIn(24, 30)
        val masque = (0xFFFFFFFFL shl (32 - prefixe)) and 0xFFFFFFFFL
        val base = moi and masque
        val dernier = base or (masque.inv() and 0xFFFFFFFFL)
        val liste = ArrayList<String>()
        for (n in (base + 1) until dernier) if (n != moi) liste.add(versTexte(n))
        return liste
    }

    /** Demande /presence à ip:port. Renvoie le PC s'il répond comme Screeno, sinon null. */
    fun presence(ip: String, port: Int, delaiConnexionMs: Int = 400, delaiLectureMs: Int = 800): Pc? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL("http://$ip:$port/presence").openConnection() as HttpURLConnection
            conn.connectTimeout = delaiConnexionMs
            conn.readTimeout = delaiLectureMs
            conn.useCaches = false
            if (conn.responseCode != 200) return null
            val texte = conn.inputStream.bufferedReader().use { it.readText().take(2000) }
            val j = JSONObject(texte)
            if (j.optString("app") != "screeno") return null
            Pc(ip, j.optInt("port", port), j.optString("nom", ip), j.optBoolean("appairage", false))
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Demande une clé au PC (POST /appairer, sans clé ni Telegram). Ne fonctionne que si la fenêtre d'appairage du PC est ouverte. */
    fun appairer(pc: Pc, telephone: String): ResultatAppairage {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL("http://${pc.ip}:${pc.port}/appairer").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 2500
            conn.readTimeout = 5000
            conn.useCaches = false
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(JSONObject().put("telephone", telephone).toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val flux = if (code < 400) conn.inputStream else conn.errorStream
            val j = JSONObject(flux?.bufferedReader()?.use { it.readText().take(2000) } ?: "{}")
            when {
                code == 200 && Regex("^[A-Fa-f0-9]{16,64}$").matches(j.optString("cle")) ->
                    ResultatAppairage.Cle(j.getString("cle").lowercase(), j.optString("nom", pc.nom))
                code == 403 -> ResultatAppairage.Refuse(j.optString("aide", "Sur le PC, appuyez sur Ctrl+Alt+S puis réessayez dans les 2 minutes."))
                else -> ResultatAppairage.Echec("réponse $code du PC")
            }
        } catch (e: Exception) {
            ResultatAppairage.Echec("PC injoignable")
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Balaye le réseau de chaque carte USB sur le port donné, en parallèle, et renvoie les PC Screeno trouvés.
     */
    fun chercher(port: Int = PORT_PAR_DEFAUT, cartes: List<CarteUsb> = cartesUsb()): List<Pc> {
        val ips = LinkedHashSet<String>()
        for (c in cartes) ips.addAll(candidats(c))
        if (ips.isEmpty()) return emptyList()
        val pool = Executors.newFixedThreadPool(48)
        try {
            val taches = ips.map { ip -> Callable { presence(ip, port) } }
            return pool.invokeAll(taches).mapNotNull { f -> try { f.get() } catch (_: Exception) { null } }
        } finally {
            pool.shutdownNow()
        }
    }
}
