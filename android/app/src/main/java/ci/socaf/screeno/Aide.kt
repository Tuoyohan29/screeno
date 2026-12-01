package ci.socaf.screeno

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

// ======================================================================== 11 · Aide

/** Aide (bouton « ? » de l'accueil) : installer, Ctrl+Alt+S, sécurité, Modem USB. `chapitre` = 1 à 4 : on arrive dessus. */
class EcranAide(
    context: Context, private val ui: Ui, chapitre: Int, versionApp: String,
    surRetour: () -> Unit, private val surConnexionManuelle: (String) -> Unit,
) : LinearLayout(context) {
    private val defile = ScrollView(context)
    private val chapitres = ArrayList<View>()
    private val puces = ArrayList<TextView>()

    init {
        orientation = VERTICAL
        setBackgroundColor(Couleur.BLANC)
        val entete = ui.rangee()
        entete.setPadding(ui.px(20), ui.px(8), ui.px(20), 0)
        entete.addView(ui.boutonRond(R.drawable.ic_retour, desc = "Retour").apply { setOnClickListener { surRetour() } })
        entete.addView(ui.txt("Aide", 24f, Couleur.ENCRE, ui.titre).apply { letterSpacing = -0.02f; gravity = Gravity.CENTER }, ui.lp(0, -2, poids = 1f))
        entete.addView(View(context), ui.lp(ui.px(44), ui.px(44)))
        addView(entete, LayoutParams(-1, ui.px(60)))

        val colonne = ui.colonne()
        // Sommaire : touche une puce, l'aide saute au chapitre
        val sommaire = ui.rangee().apply { setPadding(ui.px(16), ui.px(4), ui.px(16), 0) }
        listOf("Installer", "Ctrl+Alt+S", "Sécurité", "Modem USB").forEachIndexed { i, nom ->
            val p = ui.txt(nom, 14f, Couleur.ENCRE, ui.moyen).apply {
                gravity = Gravity.CENTER; setPadding(ui.px(10), 0, ui.px(10), 0); minimumHeight = ui.px(34); maxLines = 1
                background = ui.forme(Couleur.BLEU_50, 999f)
                setOnClickListener { aller(i) }
            }
            puces.add(p)
            sommaire.addView(p, ui.lp(-2, ui.px(34), debut = if (i == 0) 0 else 5))
        }
        colonne.addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(sommaire) })
        ui.apparait(sommaire, 0)

        // 1 · Installer
        val c1 = chapitre(1, "Installer Screeno sur le PC", "Une seule fois, sur le PC Windows.", false)
        val pas = ui.colonne()
        fun pasN(n: Int, texte: CharSequence, petit: String?) = ui.rangee().apply {
            gravity = Gravity.TOP
            addView(ui.txt(n.toString(), 15f, Color.WHITE, ui.titre).apply { gravity = Gravity.CENTER; background = ui.rond(Couleur.BLEU) }, ui.lp(ui.px(30), ui.px(30)))
            val col = ui.colonne()
            col.addView(ui.txt(texte, 16f, Couleur.ENCRE, ui.texte, 1.15f))
            if (petit != null) col.addView(ui.txt(petit, 14f, Couleur.GRIS_600), ui.lp(-2, -2, haut = 2))
            addView(col, ui.lp(0, -2, debut = 12, poids = 1f))
        }
        pas.addView(pasN(1, avecCode("Copier ", "Screeno.exe", " sur le PC"), "Un seul fichier : ni Node.js, ni compte"))
        pas.addView(pasN(2, avecCode("Double-clic sur ", "Screeno.exe", ""), "Il s'installe tout seul, sans fenêtre ; un message confirme"), ui.lp(-1, -2, haut = 12))
        pas.addView(pasN(3, "C'est tout : Screeno démarre avec le PC", "Raccourci dans « Démarrage » et sur le Bureau"), ui.lp(-1, -2, haut = 12))
        c1.addView(pas, ui.lp(-1, -2, haut = 16))
        colonne.addView(c1, margeChapitre()); chapitres.add(c1)

        // 2 · Autoriser un téléphone
        val c2 = chapitre(2, "Autoriser un téléphone", "Le premier téléphone est accepté tout seul. Pour un autre, ou après un refus :", false)
        val touches = ui.rangee().apply { gravity = Gravity.CENTER }
        val taille = ((ui.largeurDp - 32f - 40f - 4 * 10f - 2 * 14f) / 3f).toInt().coerceIn(52, 70)
        fun plus() = ui.txt("+", 22f, Couleur.GRIS_600, ui.titre)
        touches.addView(ui.touche("Ctrl", false, taille, 0)); touches.addView(plus(), ui.lp(-2, -2, debut = 10, fin = 10))
        touches.addView(ui.touche("Alt", false, taille, 1)); touches.addView(plus(), ui.lp(-2, -2, debut = 10, fin = 10))
        touches.addView(ui.touche("S", true, taille, 2))
        c2.addView(touches, ui.lp(-1, -2, haut = 18))
        c2.addView(ui.txt(ui.melange("L'appairage reste ouvert " to false, "2 minutes" to true, ". Inutile de voir l'écran du PC." to false, couleurGras = Couleur.ENCRE), 16f, Couleur.GRIS_600), ui.lp(-2, -2, haut = 20))
        colonne.addView(c2, margeChapitre()); chapitres.add(c2)

        // 3 · Rien ne sort du câble (fond sombre)
        val c3 = chapitre(3, "Rien ne sort du câble", "L'image va du PC au téléphone, et nulle part ailleurs.", true)
        val g = ui.colonne()
        fun garantie(icone: Int, titre: String, sous: String) = ui.rangee().apply {
            gravity = Gravity.TOP
            addView(FrameLayout(context).apply { background = ui.forme(Couleur.alpha(Couleur.CITRON, .14f), 14f); addView(ui.ic(icone, 22, Couleur.CITRON), ui.flp(-2, -2, Gravity.CENTER)) }, ui.lp(ui.px(40), ui.px(40)))
            val col = ui.colonne()
            col.addView(ui.txt(titre, 16f, Couleur.BLANC, ui.gras))
            col.addView(ui.txt(sous, 15f, Couleur.alpha(Color.WHITE, .7f), ui.texte, 1.15f), ui.lp(-2, -2, haut = 2))
            addView(col, ui.lp(0, -2, debut = 12, poids = 1f))
        }
        g.addView(garantie(R.drawable.ic_usb, "Ni Internet, ni Wi-Fi", "L'image passe uniquement par le câble USB."))
        g.addView(garantie(R.drawable.ic_cle, "Une clé secrète", "24 caractères lient ce téléphone à ce PC."), ui.lp(-1, -2, haut = 14))
        g.addView(garantie(R.drawable.ic_oeil, "Lecture seule", "Le téléphone voit l'écran, il ne commande pas le PC."), ui.lp(-1, -2, haut = 14))
        c3.addView(g, ui.lp(-1, -2, haut = 16))
        colonne.addView(c3, margeChapitre()); chapitres.add(c3)

        // 4 · Activer le Modem USB
        val c4 = chapitre(4, "Activer le Modem USB", null, false)
        c4.addView(ui.chemin(false, "Autres Android : Partage via USB", apparition = false), ui.lp(-1, -2, haut = 14))
        colonne.addView(c4, margeChapitre()); chapitres.add(c4)

        // Connexion manuelle (secours, comme en 0.2.0)
        val manuel = ui.colonne().apply { background = ui.forme(Couleur.BLANC, 28f, Couleur.GRIS_100, 2f); setPadding(ui.px(20), ui.px(18), ui.px(20), ui.px(18)) }
        manuel.addView(ui.txt("Connexion manuelle (secours)", 16f, Couleur.ENCRE, ui.gras))
        manuel.addView(ui.txt("Si la recherche automatique ne trouve rien, saisissez l'adresse du PC.", 14f, Couleur.GRIS_600, ui.texte, 1.15f), ui.lp(-2, -2, haut = 4))
        val champ = EditText(context).apply {
            hint = "IP:port, ex. 192.168.123.181:4910"
            setHintTextColor(Couleur.GRIS_600)
            setTextColor(Couleur.ENCRE)
            typeface = ui.texte
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSingleLine()
            background = ui.forme(Couleur.BLEU_50, 16f)
            setPadding(ui.px(14), ui.px(10), ui.px(14), ui.px(10))
            setOnEditorActionListener { _, _, _ -> surConnexionManuelle(text.toString()); true }
        }
        manuel.addView(champ, ui.lp(-1, ui.px(48), haut = 12))
        manuel.addView(Bouton(context, ui, "Connecter", Bouton.DISCRET).apply { setOnClickListener { surConnexionManuelle(champ.text.toString()) } }, ui.lp(-1, -2, haut = 4))
        colonne.addView(manuel, margeChapitre())

        val fin = ui.colonne().apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(ui.px(24), ui.px(26), ui.px(24), ui.px(20)) }
        fin.addView(LogoView(context, ui).apply { layoutParams = LayoutParams(ui.px(28), ui.px(32)) })
        fin.addView(ui.txt("Screeno · open source (licence MIT) · SOCAF", 14f, Couleur.GRIS_600).apply { gravity = Gravity.CENTER }, ui.lp(-2, -2, haut = 8))
        if (versionApp.isNotEmpty()) fin.addView(ui.txt("Version $versionApp", 13f, Couleur.GRIS_600).apply { gravity = Gravity.CENTER }, ui.lp(-2, -2, haut = 4))
        colonne.addView(fin)

        defile.apply { isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; addView(colonne) }
        addView(defile, LayoutParams(-1, 0, 1f))
        coloriser(chapitre - 1)
        if (chapitre > 1) Handler(Looper.getMainLooper()).post { defile.post { aller(chapitre - 1) } }
    }

    private fun margeChapitre() = ui.lp(-1, -2, haut = 18, debut = 16, fin = 16)

    private fun aller(i: Int) {
        coloriser(i)
        val v = chapitres.getOrNull(i) ?: return
        defile.smoothScrollTo(0, max(0, v.top - ui.px(70)))
    }

    private fun coloriser(actif: Int) {
        puces.forEachIndexed { i, p ->
            p.background = ui.forme(if (i == actif) Couleur.ENCRE else Couleur.BLEU_50, 999f)
            p.setTextColor(if (i == actif) Color.WHITE else Couleur.ENCRE)
        }
    }

    private fun avecCode(avant: String, code: String, apres: String): CharSequence {
        val s = SpannableStringBuilder(avant)
        val d = s.length
        s.append(code)
        s.setSpan(TypefaceSpan("monospace"), d, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.setSpan(RelativeSizeSpan(.88f), d, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.setSpan(BackgroundColorSpan(Couleur.BLANC), d, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.append(apres)
        return s
    }

    /** Un chapitre : carte arrondie, grand numéro en filigrane à droite, titre en Bricolage. */
    private fun chapitre(n: Int, titre: String, intro: String?, sombre: Boolean): LinearLayout {
        val carte = CarteChapitre(context, ui, n.toString(), if (sombre) Couleur.alpha(Color.WHITE, .08f) else Couleur.BLEU_100)
        carte.background = ui.forme(if (sombre) Couleur.ENCRE else Couleur.BLEU_50, 28f)
        carte.setPadding(ui.px(20), ui.px(22), ui.px(20), ui.px(22))
        val entete = FrameLayout(context)
        entete.clipChildren = false
        entete.addView(ui.txt(titre, 23f, if (sombre) Couleur.BLANC else Couleur.ENCRE, ui.titre, 1.0f).apply { letterSpacing = -0.02f },
            FrameLayout.LayoutParams(-2, -2).apply { rightMargin = ui.px(36) })
        carte.addView(entete, LayoutParams(-1, -2))
        if (intro != null) carte.addView(ui.txt(intro, 16f, if (sombre) Couleur.alpha(Color.WHITE, .72f) else Couleur.GRIS_600, ui.texte, 1.15f), ui.lp(-2, -2, haut = 6))
        ui.apparait(carte, Ui.D[min(n, 5)])
        return carte
    }
}

// ======================================================================== 08-10 · Écran en direct : barre, indice, reconnexion, gestes

/** Ce qui se pose par-dessus l'image du PC : barre pilule (quitter, lien, zoom, aide), indice, panneau de reconnexion, aide des gestes. */
class DirectOverlay(
    context: Context, private val ui: Ui, private val surQuitter: () -> Unit, private val surMoins: () -> Unit, private val surPlus: () -> Unit,
    private val surAide: () -> Unit, private val surGestesCompris: () -> Unit,
) : FrameLayout(context) {
    companion object { const val CONNEXION = 0; const val DIRECT = 1; const val PERDU = 2 }

    private val barre = LinearLayout(context)
    private val voyant = Voyant(context, ui)
    private val nom = ui.txt("", 14f, Color.WHITE, ui.moyen).apply { isSingleLine = true }
    private val signal = BarresSignal(context, ui)
    private val zoomTxt = ui.txt("100 %", 14f, Color.WHITE, ui.gras).apply { gravity = Gravity.CENTER; minWidth = ui.px(44) }
    private val rythme = Handler(Looper.getMainLooper())
    private var etat = CONNEXION
    private var panneau: View? = null
    private var gestes: View? = null
    private var indice: View? = null
    private val cacher = Runnable { if (etat == DIRECT && gestes == null) masquerBarre() }
    private var barreVisible = true
    private var nomPc = ""

    init {
        barre.apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = ui.forme(Couleur.alpha(Couleur.BLEU_950, .78f), 999f)
            setPadding(ui.px(5), ui.px(5), ui.px(5), ui.px(5))
            elevation = ui.dp(6)
        }
        fun btn(icone: Int, desc: String, clic: () -> Unit) = FrameLayout(context).apply {
            isClickable = true; isFocusable = true; contentDescription = desc
            addView(ui.ic(icone, 20, Color.WHITE), ui.flp(-2, -2, Gravity.CENTER))
            setOnClickListener { clic(); montrerBarre() }
        }
        fun sep() = View(context).apply { setBackgroundColor(Couleur.alpha(Color.WHITE, .18f)) }
        barre.addView(btn(R.drawable.ic_fermer, "Quitter") { surQuitter() }, ui.lp(ui.px(44), ui.px(44)))
        barre.addView(sep(), ui.lp(ui.px(1), ui.px(24), debut = 6, fin = 6))
        val etatLigne = ui.rangee().apply { setPadding(ui.px(6), 0, ui.px(6), 0) }
        etatLigne.addView(voyant, ui.lp(ui.px(18), ui.px(18)))
        etatLigne.addView(nom, ui.lp(-2, -2, debut = 6))
        etatLigne.addView(signal, ui.lp(-2, -2, debut = 8))
        barre.addView(etatLigne)
        barre.addView(sep(), ui.lp(ui.px(1), ui.px(24), debut = 6, fin = 6))
        barre.addView(btn(R.drawable.ic_moins, "Dézoomer") { surMoins() }, ui.lp(ui.px(44), ui.px(44)))
        barre.addView(zoomTxt)
        barre.addView(btn(R.drawable.ic_plus, "Zoomer") { surPlus() }, ui.lp(ui.px(44), ui.px(44)))
        barre.addView(sep(), ui.lp(ui.px(1), ui.px(24), debut = 6, fin = 6))
        barre.addView(btn(R.drawable.ic_aide, "Aide") { surAide() }, ui.lp(ui.px(44), ui.px(44)))
        addView(barre, ui.flp(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL, haut = 12))
        if (ui.anime) { barre.alpha = 0f; barre.translationY = -ui.dp(16); barre.animate().alpha(1f).translationY(0f).setStartDelay(300).setDuration(900).setInterpolator(Ui.SPRING).start() }
        majEtat(CONNEXION, "", 0, 3)
    }

    /** Écrit l'état du lien dans la barre et montre / cache le panneau de reconnexion. */
    fun majEtat(e: Int, nomDuPc: String, essai: Int, force: Int) {
        val change = e != etat
        etat = e
        nomPc = nomDuPc
        nom.text = when (e) { PERDU -> "Reconnexion…"; CONNEXION -> "Connexion…"; else -> nomDuPc }
        voyant.colorer(if (e == DIRECT) Couleur.CITRON else Couleur.BLEU_500)
        signal.niveau = if (e == DIRECT) force else 1
        if (e == PERDU) { montrerPanneau(essai); montrerBarre(garder = true) }
        else { retirerPanneau(); if (e == DIRECT) { if (change) { montrerIndice(); montrerBarre() } } else montrerBarre(garder = true) }
    }

    fun majZoom(pourcent: Int) { zoomTxt.text = "$pourcent %" }

    fun montrerBarre(garder: Boolean = false) {
        rythme.removeCallbacks(cacher)
        if (!barreVisible) {
            barreVisible = true
            barre.visibility = View.VISIBLE
            barre.animate().alpha(1f).translationY(0f).setStartDelay(0).setDuration(500).setInterpolator(Ui.SPRING).start()
        }
        if (!garder && etat == DIRECT) rythme.postDelayed(cacher, 3000)
    }

    private fun masquerBarre() {
        barreVisible = false
        barre.animate().alpha(0f).translationY(-ui.dp(16)).setStartDelay(0).setDuration(600).setInterpolator(Ui.SPRING).withEndAction { if (!barreVisible) barre.visibility = View.INVISIBLE }.start()
    }

    // ---- Indice « Double-tap : écran entier »
    private fun montrerIndice() {
        if (indice != null || gestes != null) return
        val i = ui.txt("Double-tap : écran entier", 13f, Couleur.alpha(Color.WHITE, .75f), ui.moyen).apply {
            background = ui.forme(Couleur.alpha(Couleur.BLEU_950, .6f), 999f); setPadding(ui.px(12), ui.px(9), ui.px(12), ui.px(9))
        }
        indice = i
        addView(i, ui.flp(-2, -2, Gravity.BOTTOM or Gravity.START, bas = 24, debut = 48))
        if (ui.anime) { i.alpha = 0f; i.animate().alpha(1f).setStartDelay(1200).setDuration(900).start() }
        rythme.postDelayed({ i.animate().alpha(0f).setStartDelay(0).setDuration(700).withEndAction { removeView(i); if (indice === i) indice = null }.start() }, 7000)
    }

    // ---- 10 · Connexion perdue
    private fun montrerPanneau(essai: Int) {
        val n = max(1, essai)
        val existant = panneau
        if (existant != null) { (existant.tag as? TextView)?.text = texteEssai(n); return }
        val p = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = ui.forme(Couleur.alpha(Couleur.BLEU_950, .78f), 28f)
            setPadding(ui.px(26), ui.px(22), ui.px(26), ui.px(22))
            elevation = ui.dp(8)
        }
        val logo = LogoView(context, ui, LogoView.RECONNEXION)
        p.addView(logo, ui.lp(ui.px(72), ui.px(81), fin = 20))
        val col = ui.colonne()
        val titre = ui.txt("On se reconnecte", 25f, Color.WHITE, ui.titre, 1.0f).apply { letterSpacing = -0.02f }
        ui.pointsQuiBougent(titre, "On se reconnecte")
        col.addView(titre)
        val texte = ui.txt(texteEssai(n), 16f, Couleur.alpha(Color.WHITE, .85f), ui.texte, 1.15f)
        col.addView(texte, ui.lp(-2, -2, haut = 6))
        val verifs = ui.rangee().apply { }
        verifs.addView(ui.puce("Câble bien branché ?", R.drawable.ic_usb, Couleur.alpha(Color.WHITE, .1f), Color.WHITE, Couleur.CITRON, 13f, 32))
        verifs.addView(ui.puce("Modem USB toujours actif ?", R.drawable.ic_partage, Couleur.alpha(Color.WHITE, .1f), Color.WHITE, Couleur.CITRON, 13f, 32), ui.lp(-2, -2, debut = 8))
        col.addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(verifs) }, ui.lp(-2, -2, haut = 10))
        p.addView(col, ui.lp(0, -2, poids = 1f))
        p.tag = texte
        panneau = p
        addView(p, FrameLayout.LayoutParams(ui.px(min(560f, ui.largeurDp - 120f)), -2, Gravity.CENTER))
        ui.apparait(p, 200)
    }

    private fun texteEssai(n: Int) = "La liaison avec le PC s'est coupée. Screeno réessaie tout seul (essai $n) et garde la dernière image."

    private fun retirerPanneau() {
        val p = panneau ?: return
        panneau = null
        p.animate().alpha(0f).setDuration(400).withEndAction { removeView(p) }.start()
    }

    // ---- 09 · Aide des gestes
    fun montrerGestes() {
        if (gestes != null) return
        val voile = FrameLayout(context).apply { setBackgroundColor(Couleur.alpha(Couleur.BLEU_950, .78f)); isClickable = true; setPadding(0, ui.px(56), 0, 0) }
        val col = ui.colonne().apply { gravity = Gravity.CENTER_HORIZONTAL }
        val h = ui.txt("Trois gestes, c'est tout", 24f, Color.WHITE, ui.titre).apply { letterSpacing = -0.02f; gravity = Gravity.CENTER }
        col.addView(h); ui.apparait(h, 200)
        val largeurTuile = ((ui.largeurDp - 96f - 28f) / 3f).coerceIn(130f, 190f)
        val tuiles = ui.rangee().apply { gravity = Gravity.TOP; isBaselineAligned = false }
        listOf(Triple(0, "2 doigts écartés", "zoomer sur un détail"), Triple(1, "1 doigt qui glisse", "se déplacer dans l'image"), Triple(2, "Double-tap", "zoom, puis retour à l'écran entier")).forEachIndexed { i, (g, t, s) ->
            val tuile = ui.colonne().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                background = ui.forme(Couleur.alpha(Color.WHITE, .1f), 24f, Couleur.alpha(Color.WHITE, .16f), 1f)
                setPadding(ui.px(12), ui.px(16), ui.px(12), ui.px(14))
            }
            tuile.addView(GesteView(context, ui, g))
            tuile.addView(ui.txt(t, 16f, Color.WHITE, ui.gras).apply { gravity = Gravity.CENTER }, ui.lp(-2, -2, haut = 10))
            tuile.addView(ui.txt(s, 14f, Couleur.alpha(Color.WHITE, .78f), ui.texte, 1.15f).apply { gravity = Gravity.CENTER }, ui.lp(-2, -2, haut = 6))
            tuiles.addView(tuile, ui.lp(ui.px(largeurTuile), -1, debut = if (i == 0) 0 else 14))
            ui.apparait(tuile, 350L + 150L * i)
        }
        col.addView(tuiles, ui.lp(-2, -2, haut = 18))
        val ok = Bouton(context, ui, "Compris", Bouton.CITRON).apply { setOnClickListener { fermerGestes(); surGestesCompris() } }
        col.addView(ok, ui.lp(-2, ui.px(48), haut = 18))
        ui.apparait(ok, 800)
        voile.addView(col, ui.flp(-2, -2, Gravity.CENTER))
        gestes = voile
        addView(voile, LayoutParams(-1, -1))
        if (ui.anime) { voile.alpha = 0f; voile.animate().alpha(1f).setDuration(600).start() }
        rythme.removeCallbacks(cacher)
    }

    fun gestesOuverts() = gestes != null

    fun fermerGestes() {
        val g = gestes ?: return
        gestes = null
        g.animate().alpha(0f).setDuration(350).withEndAction { removeView(g) }.start()
        montrerBarre()
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); rythme.removeCallbacksAndMessages(null) }
}

/** Carte d'un chapitre de l'aide : fond arrondi (28 dp) et grand numéro en filigrane en haut à droite, coupés aux bords de la carte. */
class CarteChapitre(context: Context, private val ui: Ui, private val numero: String, private val couleurNumero: Int) : LinearLayout(context) {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ui.titre; color = couleurNumero; letterSpacing = -0.05f
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 96f, context.resources.displayMetrics)
    }
    private val forme = android.graphics.Path()

    init { orientation = VERTICAL; setWillNotDraw(false) }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        forme.reset(); forme.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), ui.dp(28), ui.dp(28), android.graphics.Path.Direction.CW)
    }

    override fun onDraw(cv: android.graphics.Canvas) {
        cv.save(); cv.clipPath(forme)
        cv.drawText(numero, width - ui.dp(16) - p.measureText(numero), ui.dp(70), p)
        cv.restore()
    }
}
