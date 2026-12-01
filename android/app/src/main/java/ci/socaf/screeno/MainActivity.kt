package ci.socaf.screeno

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Une seule activité, deux écrans : l'accueil (recherche du PC sur le câble USB) et le direct (écran du PC, zoomable).
 */
class MainActivity : Activity(), FluxMjpeg.Ecouteur {
    private lateinit var reglages: Reglages

    // Accueil
    private lateinit var accueil: ScrollView
    private lateinit var statut: TextView
    private lateinit var listePc: LinearLayout
    private lateinit var messageCle: TextView
    private lateinit var champManuel: EditText

    // Direct
    private var direct: FrameLayout? = null
    private var vue: ZoomView? = null
    private var etatDirect: TextView? = null
    private var flux: FluxMjpeg? = null
    private var pcAffiche: Pc? = null

    @Volatile private var generationRecherche = 0
    private var dernierResultat: List<Pc> = emptyList()

    // Ouverture automatique : un seul PC trouvé = l'écran s'ouvre sans clic (sauf si on vient de le fermer soi-même).
    private var autoOuvrir = true
    private var visible = false
    private var appairageEnCours = false
    private var refusePour: String? = null

    private val BG = Color.parseColor("#0E1116")
    private val TEXTE = Color.parseColor("#E6EDF3")
    private val DISCRET = Color.parseColor("#8B949E")
    private val ACCENT = Color.parseColor("#4DA3FF")
    private val VERT = Color.parseColor("#2EA043")
    private val ORANGE = Color.parseColor("#D29922")
    private val ROUGE = Color.parseColor("#F85149")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reglages = Reglages(this)
        accueil = construireAccueil()
        montrerAccueil()
        traiterIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        traiterIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        visible = true
        if (direct == null) lancerRecherche()
        else flux?.demarrer()
    }

    override fun onPause() {
        super.onPause()
        visible = false
        autoOuvrir = true // en revenant dans l'appli, l'écran se rouvre tout seul
        arreterRecherche()
        flux?.arreter()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (direct != null) fermerDirect() else super.onBackPressed()
    }

    // ---------------------------------------------------------------- Appairage (screeno://ip:port/?k=clé)

    private fun traiterIntent(i: Intent?) {
        val data: Uri = i?.data ?: return
        if (data.scheme != "screeno") return
        setIntent(Intent())
        val cle = data.getQueryParameter("k") ?: ""
        val hote = data.host ?: ""
        val port = if (data.port > 0) data.port else PORT_PAR_DEFAUT
        if (!Regex("^[A-Fa-f0-9]{16,64}$").matches(cle) || hote.isEmpty()) {
            Toast.makeText(this, "Lien Screeno invalide", Toast.LENGTH_LONG).show()
            return
        }
        reglages.cle = cle.lowercase()
        reglages.dernierHote = hote
        reglages.dernierPort = port
        Toast.makeText(this, "Appairage enregistré", Toast.LENGTH_SHORT).show()
        majMessageCle()
        Thread {
            val pc = Reseau.presence(hote, port, 1500, 2000)
            runOnUiThread {
                if (pc != null) {
                    reglages.enregistrer(pc.nom, cle.lowercase())
                    majMessageCle()
                    Toast.makeText(this, "Appairé avec ${pc.nom}", Toast.LENGTH_SHORT).show()
                    ouvrirDirect(pc, cle.lowercase())
                } else {
                    Toast.makeText(this, "Clé enregistrée, PC pas encore joignable", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    // ---------------------------------------------------------------- Recherche du PC

    private fun lancerRecherche() {
        val ma = ++generationRecherche
        Thread {
            var connus: List<Pc> = emptyList()
            while (ma == generationRecherche) {
                val cartes = Reseau.cartesUsb()
                var trouves: List<Pc> = emptyList()
                if (cartes.isNotEmpty()) {
                    // On revérifie d'abord les PC déjà vus (rapide), sinon on balaye tout le réseau du modem.
                    if (connus.isNotEmpty()) trouves = connus.mapNotNull { Reseau.presence(it.ip, it.port) }
                    if (trouves.isEmpty()) {
                        trouves = Reseau.chercher(PORT_PAR_DEFAUT, cartes)
                        val h = reglages.dernierHote
                        if (trouves.isEmpty() && h.isNotEmpty() && cartes.any { sameSubnet(it.ip, h) }) {
                            Reseau.presence(h, reglages.dernierPort)?.let { trouves = listOf(it) }
                        }
                    }
                }
                connus = trouves
                if (ma != generationRecherche) return@Thread
                runOnUiThread { if (ma == generationRecherche) afficherResultats(cartes, trouves) }
                try { Thread.sleep(if (trouves.isEmpty()) 1500 else 3000) } catch (_: InterruptedException) { return@Thread }
            }
        }.also { it.isDaemon = true }.start()
    }

    private fun sameSubnet(a: String, b: String) = a.substringBeforeLast('.') == b.substringBeforeLast('.')

    private fun arreterRecherche() { generationRecherche++ }

    private fun afficherResultats(cartes: List<CarteUsb>, pcs: List<Pc>) {
        dernierResultat = pcs
        if (cartes.isEmpty()) {
            statut.setTextColor(ORANGE)
            statut.text = "Aucun modem USB détecté.\nBranchez le câble au PC, puis activez Réglages › Connexions › Point d'accès mobile et modem › Modem USB."
        } else if (pcs.isEmpty()) {
            statut.setTextColor(DISCRET)
            statut.text = "Modem USB : ${cartes.joinToString { "${it.nom} (${it.ip})" }}\nRecherche du PC… Vérifiez que Screeno tourne sur le PC."
        } else {
            statut.setTextColor(VERT)
            statut.text = "Modem USB : ${cartes.joinToString { it.nom }}"
        }
        listePc.removeAllViews()
        for (pc in pcs) {
            val connu = reglages.cleDe(pc.nom) != null
            val b = Button(this).apply {
                isAllCaps = false
                text = "PC détecté : ${pc.nom}\n${pc.adresse}" + if (connu) "" else "\nPremière connexion : appairage automatique"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTextColor(Color.WHITE)
                background = fond(VERT, 16f)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                setOnClickListener { agir(pc, aLaMain = true) }
            }
            listePc.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }
        // Un seul PC trouvé : on y va sans liste ni clic (connu = ouverture ; inconnu = appairage puis ouverture).
        if (pcs.size == 1 && autoOuvrir && direct == null) agir(pcs[0], aLaMain = false)
    }

    /** Ouvre l'écran du PC si on a sa clé ; sinon s'appaire d'abord (POST /appairer), puis ouvre. */
    private fun agir(pc: Pc, aLaMain: Boolean) {
        if (direct != null || appairageEnCours) return
        val cle = reglages.cleDe(pc.nom)
        if (cle != null) { ouvrirDirect(pc, cle); return }
        // Déjà refusé pour ce PC : on ne harcèle pas ; on réessaie quand le PC annonce sa fenêtre ouverte, ou si on appuie.
        if (!aLaMain && refusePour == pc.nom && !pc.appairage) return
        appairer(pc)
    }

    private fun appairer(pc: Pc) {
        appairageEnCours = true
        messageCle.setTextColor(DISCRET)
        messageCle.text = "Appairage avec ${pc.nom}…"
        Thread {
            val r = Reseau.appairer(pc, Build.MODEL ?: "Android")
            runOnUiThread {
                appairageEnCours = false
                when (r) {
                    is ResultatAppairage.Cle -> {
                        refusePour = null
                        reglages.enregistrer(pc.nom, r.cle)
                        majMessageCle()
                        if (visible && direct == null) ouvrirDirect(pc, r.cle)
                    }
                    is ResultatAppairage.Refuse -> {
                        refusePour = pc.nom
                        messageCle.setTextColor(ORANGE)
                        messageCle.text = r.aide
                    }
                    is ResultatAppairage.Echec -> {
                        refusePour = pc.nom
                        messageCle.setTextColor(ROUGE)
                        messageCle.text = "Appairage impossible : ${r.raison}."
                    }
                }
            }
        }.start()
    }

    private fun majMessageCle() {
        if (!reglages.aUnAppairage()) {
            messageCle.setTextColor(DISCRET)
            messageCle.text = "Pas encore appairé : l'appairage se fait tout seul à la première connexion au PC."
        } else {
            messageCle.setTextColor(DISCRET)
            messageCle.text = "Appairé" + (if (reglages.nomPc.isNotEmpty()) " avec ${reglages.nomPc}" else "") + "."
        }
    }

    // ---------------------------------------------------------------- Direct

    private fun ouvrirDirect(pc: Pc, cle: String) {
        if (direct != null) return
        arreterRecherche()
        pcAffiche = pc
        reglages.dernierHote = pc.ip
        reglages.dernierPort = pc.port
        val zv = ZoomView(this)
        val etat = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = fond(Color.parseColor("#B0000000"), 10f)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            text = "Connexion à ${pc.nom}…"
        }
        val fermer = Button(this).apply {
            text = "✕"
            setTextColor(Color.WHITE)
            background = fond(Color.parseColor("#80000000"), 20f)
            alpha = 0.7f
            setOnClickListener { fermerDirect() }
        }
        val racine = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(zv, FrameLayout.LayoutParams(-1, -1))
            addView(etat, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dp(12), dp(10), 0, 0) })
            addView(fermer, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(10), dp(12), 0) })
        }
        direct = racine; vue = zv; etatDirect = etat
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.also { it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        }
        setContentView(racine)
        immersif(true)
        flux = FluxMjpeg(pc, cle, pc.port, this).also { it.demarrer() }
    }

    private fun fermerDirect(rouvrirSeul: Boolean = false) {
        autoOuvrir = rouvrirSeul // fermé à la main : on reste sur l'accueil, sinon l'écran se rouvrirait aussitôt
        flux?.arreter(); flux = null
        direct = null; vue = null; etatDirect = null; pcAffiche = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        montrerAccueil()
        lancerRecherche()
    }

    private fun montrerAccueil() {
        (accueil.parent as? ViewGroup)?.removeView(accueil)
        setContentView(accueil)
        immersif(false)
        majMessageCle()
    }

    override fun surImage(image: Bitmap) { vue?.afficher(image) }

    override fun surEtat(texte: String, enDirect: Boolean) {
        val t = etatDirect ?: return
        t.text = if (enDirect) "● En direct — ${pcAffiche?.nom ?: ""}" else texte
        t.visibility = View.VISIBLE
        if (enDirect) t.postDelayed({ if (etatDirect === t && t.text.startsWith("●")) t.visibility = View.GONE }, 2500)
    }

    override fun surCleRefusee() {
        if (direct == null) return
        // Le PC ne reconnaît plus la clé : on l'oublie ; l'accueil se réappaire seul (si la fenêtre du PC est ouverte).
        pcAffiche?.let { reglages.oublier(it.nom) }
        refusePour = null
        fermerDirect(rouvrirSeul = true)
        messageCle.setTextColor(ORANGE)
        messageCle.text = "Le PC ne reconnaît plus ce téléphone. Réappairage en cours…"
    }

    override fun surNouvelleAdresse(pc: Pc) {
        pcAffiche = pc
        reglages.dernierHote = pc.ip
        reglages.dernierPort = pc.port
    }

    @Suppress("DEPRECATION")
    private fun immersif(actif: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(!actif)
            window.insetsController?.let {
                if (actif) {
                    it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                    it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                } else {
                    it.show(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                }
            }
        } else {
            window.decorView.systemUiVisibility = if (actif) {
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            } else View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    // ---------------------------------------------------------------- Construction de l'accueil (sans XML)

    private fun construireAccueil(): ScrollView {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(36), dp(22), dp(24))
        }
        fun texte(t: String, sp: Float, c: Int, gras: Boolean = false) = TextView(this).apply {
            text = t; setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); setTextColor(c)
            if (gras) setTypeface(typeface, Typeface.BOLD)
        }
        col.addView(texte("Screeno", 32f, ACCENT, true))
        col.addView(texte("L'écran du PC, en direct, par le câble USB.", 15f, DISCRET), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(20) })

        statut = texte("Recherche du modem USB…", 15f, DISCRET)
        col.addView(statut)
        listePc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listePc, LinearLayout.LayoutParams(-1, -2))
        messageCle = texte("", 14f, DISCRET)
        col.addView(messageCle, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })

        col.addView(texte("Connexion manuelle (secours)", 14f, TEXTE, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(30) })
        champManuel = EditText(this).apply {
            hint = "IP:port, ex. 192.168.123.181:4910"
            setHintTextColor(DISCRET)
            setTextColor(TEXTE)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSingleLine()
            setOnEditorActionListener { _, _, _ -> connexionManuelle(); true }
        }
        col.addView(champManuel, LinearLayout.LayoutParams(-1, -2))
        val bouton = Button(this).apply {
            isAllCaps = false
            text = "Connecter"
            setTextColor(Color.WHITE)
            background = fond(Color.parseColor("#30363D"), 12f)
            setOnClickListener { connexionManuelle() }
        }
        col.addView(bouton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        col.addView(texte("Screeno ${versionApp()} · logiciel libre", 12f, DISCRET), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(36) })
        return ScrollView(this).apply { setBackgroundColor(BG); isFillViewport = true; addView(col) }
    }

    private fun connexionManuelle() {
        val saisie = champManuel.text.toString().trim().removePrefix("http://").trimEnd('/')
        val hote = saisie.substringBefore(':')
        val port = saisie.substringAfter(':', "").toIntOrNull() ?: PORT_PAR_DEFAUT
        if (!Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(hote)) {
            Toast.makeText(this, "Entrez une adresse comme 192.168.123.181:4910", Toast.LENGTH_LONG).show()
            return
        }
        Thread {
            val pc = Reseau.presence(hote, port, 1500, 2000)
            runOnUiThread {
                if (pc == null) Toast.makeText(this, "Aucun PC Screeno à cette adresse", Toast.LENGTH_LONG).show()
                else agir(pc, aLaMain = true)
            }
        }.start()
    }

    private fun versionApp(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (_: Exception) { "" }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun fond(couleur: Int, rayonDp: Float) = GradientDrawable().apply {
        setColor(couleur); cornerRadius = rayonDp * resources.displayMetrics.density
    }
}
