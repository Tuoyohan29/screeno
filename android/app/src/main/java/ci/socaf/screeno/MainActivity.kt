package ci.socaf.screeno

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast

/**
 * Une seule activité. Écrans (planche de design) : 01 chargement · 02-04 premier lancement · 05 recherche du PC (+ 06 feuille Modem USB)
 * · 07 appairage refusé · 08 écran du PC en direct (+ 09 aide des gestes, 10 connexion perdue) · 11 aide.
 * Le comportement de 0.2.0 ne change pas : appairage automatique, un seul PC trouvé = ouverture directe.
 */
class MainActivity : Activity(), FluxMjpeg.Ecouteur {
    private enum class Ecran { CHARGEMENT, INTRO, RECHERCHE, REFUS, AIDE, DIRECT }

    private lateinit var ui: Ui
    private lateinit var reglages: Reglages
    private val rythme = Handler(Looper.getMainLooper())

    private var ecran = Ecran.CHARGEMENT
    private var etapeIntro = 1
    private var recherche: EcranRecherche? = null
    private var retourAide = Ecran.RECHERCHE
    private var refusPc: Pc? = null
    private var refusAide = ""

    // Direct
    private var direct: FrameLayout? = null
    private var vue: ZoomView? = null
    private var surcouche: DirectOverlay? = null
    private var flux: FluxMjpeg? = null
    private var pcAffiche: Pc? = null
    private var imagesDepuisTic = 0
    private var forceLien = 3
    private var enDirectMaintenant = false

    @Volatile private var generationRecherche = 0
    private var dernieresCartes: List<CarteUsb> = emptyList()
    private var dernierPcs: List<Pc> = emptyList()
    private var debutRecherche = 0L

    // Ouverture automatique : un seul PC trouvé = l'écran s'ouvre sans clic (sauf si on vient de le fermer soi-même).
    private var autoOuvrir = true
    private var visible = false
    private var appairageEnCours = false
    private var refusePour: String? = null
    private var note: String? = null

    private val ticLien = object : Runnable {
        override fun run() {
            val n = imagesDepuisTic
            imagesDepuisTic = 0
            forceLien = if (n >= 5) 3 else if (n >= 2) 2 else 1
            val nom = pcAffiche?.nom ?: ""
            if (enDirectMaintenant) surcouche?.majEtat(DirectOverlay.DIRECT, nom, 0, forceLien)
            rythme.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        reglages = Reglages(this)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        montrerChargement()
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
        when (ecran) {
            Ecran.DIRECT -> if (surcouche?.gestesOuverts() == true) surcouche?.fermerGestes() else fermerDirect()
            Ecran.AIDE -> quitterAide()
            Ecran.REFUS -> montrerRecherche()
            Ecran.RECHERCHE -> if (recherche?.fermerFeuille() != true) super.onBackPressed()
            Ecran.INTRO -> if (etapeIntro > 1) montrerIntro(etapeIntro - 1) else super.onBackPressed()
            else -> super.onBackPressed()
        }
    }

    // ---------------------------------------------------------------- Navigation entre les écrans

    private fun afficher(v: View, fond: Int, iconesSombres: Boolean) {
        setContentView(v)
        barres(fond, iconesSombres)
        if (ui.anime) { v.alpha = 0f; v.animate().alpha(1f).setDuration(250).start() }
    }

    @Suppress("DEPRECATION")
    private fun barres(fond: Int, iconesSombres: Boolean) {
        window.statusBarColor = fond
        window.navigationBarColor = fond
        if (Build.VERSION.SDK_INT >= 30) {
            val masque = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (iconesSombres) masque else 0, masque)
        } else {
            var f = window.decorView.systemUiVisibility
            val m = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            f = if (iconesSombres) f or m else f and m.inv()
            window.decorView.systemUiVisibility = f
        }
    }

    private fun montrerChargement() {
        ecran = Ecran.CHARGEMENT
        afficher(EcranChargement(this, ui), Couleur.BLEU, false)
        rythme.postDelayed({ apresChargement() }, if (ui.anime) 2800L else 600L)
    }

    private fun apresChargement() {
        if (ecran != Ecran.CHARGEMENT) return
        if (!reglages.introVue && !reglages.aUnAppairage()) montrerIntro(1) else montrerRecherche()
    }

    private fun montrerIntro(n: Int) {
        ecran = Ecran.INTRO
        etapeIntro = n
        recherche = null
        afficher(EcranIntro(this, ui, n,
            surSuivant = { if (n < 3) montrerIntro(n + 1) else finIntro() },
            surPasser = { finIntro() },
            surReglages = { ouvrirReglagesPartage(this) },
            surRevoir = { montrerIntro(1) }), Couleur.BLANC, true)
    }

    private fun finIntro() {
        reglages.introVue = true
        montrerRecherche()
    }

    private fun montrerRecherche() {
        ecran = Ecran.RECHERCHE
        if (debutRecherche == 0L) debutRecherche = SystemClock.elapsedRealtime()
        val r = EcranRecherche(this, ui, debutRecherche,
            surAide = { montrerAide(1, Ecran.RECHERCHE) },
            surServeur = { montrerAide(1, Ecran.RECHERCHE) },
            surReglages = { ouvrirReglagesPartage(this) },
            surPc = { agir(it, aLaMain = true) })
        recherche = r
        afficher(r, Couleur.BLANC, true)
        rafraichirRecherche()
        traiterResultats()
    }

    private fun montrerRefus(pc: Pc, aide: String) {
        if (ecran == Ecran.DIRECT) return
        ecran = Ecran.REFUS
        refusPc = pc; refusAide = aide
        recherche = null
        afficher(EcranRefus(this, ui, pc.nom, aide,
            surAide = { montrerAide(1, Ecran.REFUS) },
            surReessayer = { agir(pc, aLaMain = true) },
            surPourquoi = { montrerAide(2, Ecran.REFUS) }), Couleur.BLANC, true)
    }

    private fun montrerAide(chapitre: Int, retour: Ecran) {
        retourAide = retour
        ecran = Ecran.AIDE
        recherche = null
        afficher(EcranAide(this, ui, chapitre, versionApp(), surRetour = { quitterAide() }, surConnexionManuelle = { connexionManuelle(it) }), Couleur.BLANC, true)
    }

    private fun quitterAide() {
        val pc = refusPc
        if (retourAide == Ecran.REFUS && pc != null) montrerRefus(pc, refusAide) else montrerRecherche()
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
        Thread {
            val pc = Reseau.presence(hote, port, 1500, 2000)
            runOnUiThread {
                if (pc != null) {
                    reglages.enregistrer(pc.nom, cle.lowercase())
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
        dernieresCartes = cartes
        dernierPcs = pcs
        if (ecran == Ecran.RECHERCHE) rafraichirRecherche()
        traiterResultats()
    }

    /** Plusieurs PC, PC fermé à la main ou appairage refusé : on laisse choisir au lieu d'ouvrir tout seul. */
    private fun montrerCartes(): Boolean {
        val pcs = dernierPcs
        return pcs.size > 1 || (pcs.size == 1 && (!autoOuvrir || refusePour == pcs[0].nom))
    }

    private fun rafraichirRecherche() {
        recherche?.maj(dernieresCartes, dernierPcs, montrerCartes(), appairageEnCours, note) { reglages.cleDe(it.nom) != null }
    }

    /** Un seul PC trouvé : on y va sans liste ni clic (connu = ouverture ; inconnu = appairage puis ouverture). */
    private fun traiterResultats() {
        if ((ecran == Ecran.RECHERCHE || ecran == Ecran.REFUS) && dernierPcs.size == 1 && autoOuvrir && direct == null) agir(dernierPcs[0], aLaMain = false)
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
        note = "Appairage avec ${pc.nom}…"
        rafraichirRecherche()
        Thread {
            val r = Reseau.appairer(pc, Build.MODEL ?: "Android")
            runOnUiThread {
                appairageEnCours = false
                when (r) {
                    is ResultatAppairage.Cle -> {
                        refusePour = null
                        note = null
                        reglages.enregistrer(pc.nom, r.cle)
                        if (visible && direct == null) ouvrirDirect(pc, r.cle) else rafraichirRecherche()
                    }
                    is ResultatAppairage.Refuse -> {
                        refusePour = pc.nom
                        note = null
                        if (direct == null) montrerRefus(pc, r.aide)
                    }
                    is ResultatAppairage.Echec -> {
                        refusePour = pc.nom
                        note = "Appairage impossible : ${r.raison}."
                        rafraichirRecherche()
                    }
                }
            }
        }.start()
    }

    private fun connexionManuelle(saisieBrute: String) {
        val saisie = saisieBrute.trim().removePrefix("http://").trimEnd('/')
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

    // ---------------------------------------------------------------- Direct

    private fun ouvrirDirect(pc: Pc, cle: String) {
        if (direct != null) return
        arreterRecherche()
        recherche = null
        note = null
        ecran = Ecran.DIRECT
        pcAffiche = pc
        reglages.dernierHote = pc.ip
        reglages.dernierPort = pc.port
        val zv = ZoomView(this)
        val sur = DirectOverlay(this, ui,
            surQuitter = { fermerDirect() },
            surMoins = { zv.zoomerDe(1f / 1.25f) },
            surPlus = { zv.zoomerDe(1.25f) },
            surAide = { surcouche?.montrerGestes() },
            surGestesCompris = { reglages.gestesVus = true })
        zv.surZoom = { sur.majZoom(it) }
        zv.surToucher = { sur.montrerBarre() }
        val racine = FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            addView(zv, FrameLayout.LayoutParams(-1, -1))
            addView(sur, FrameLayout.LayoutParams(-1, -1))
        }
        direct = racine; vue = zv; surcouche = sur
        enDirectMaintenant = false
        imagesDepuisTic = 0
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.also { it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        }
        setContentView(racine)
        immersif(true)
        sur.majEtat(DirectOverlay.CONNEXION, pc.nom, 0, 1)
        if (!reglages.gestesVus) sur.montrerGestes()
        rythme.removeCallbacks(ticLien)
        rythme.postDelayed(ticLien, 1000)
        flux = FluxMjpeg(pc, cle, pc.port, this).also { it.demarrer() }
    }

    private fun fermerDirect(rouvrirSeul: Boolean = false) {
        autoOuvrir = rouvrirSeul // fermé à la main : on reste sur la recherche, sinon l'écran se rouvrirait aussitôt
        rythme.removeCallbacks(ticLien)
        flux?.arreter(); flux = null
        direct = null; vue = null; surcouche = null; pcAffiche = null
        enDirectMaintenant = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        immersif(false)
        debutRecherche = SystemClock.elapsedRealtime()
        montrerRecherche()
        lancerRecherche()
    }

    override fun surImage(image: Bitmap) {
        imagesDepuisTic++
        vue?.afficher(image)
    }

    override fun surEtat(texte: String, enDirect: Boolean, essai: Int) {
        val sur = surcouche ?: return
        val nom = pcAffiche?.nom ?: ""
        enDirectMaintenant = enDirect
        when {
            enDirect -> { vue?.perdu(false); sur.majEtat(DirectOverlay.DIRECT, nom, 0, forceLien) }
            essai >= 1 -> { vue?.perdu(true); sur.majEtat(DirectOverlay.PERDU, nom, essai, 1) }
            else -> sur.majEtat(DirectOverlay.CONNEXION, nom, 0, 1)
        }
    }

    override fun surCleRefusee() {
        if (direct == null) return
        // Le PC ne reconnaît plus la clé : on l'oublie ; la recherche se réappaire seule (si la fenêtre du PC est ouverte).
        pcAffiche?.let { reglages.oublier(it.nom) }
        refusePour = null
        note = "Le PC ne reconnaît plus ce téléphone. Réappairage en cours…"
        fermerDirect(rouvrirSeul = true)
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

    private fun versionApp(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (_: Exception) { "" }
}
