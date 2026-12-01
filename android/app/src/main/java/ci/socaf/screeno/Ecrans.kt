package ci.socaf.screeno

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

// ======================================================================== Pièces communes

/** En-tête des écrans d'accueil : logo + « screeno » à gauche, bouton « ? » à droite (planche 05 et 07). */
fun Ui.entete(surAide: () -> Unit): LinearLayout = LinearLayout(c).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    setPadding(px(20), px(8), px(20), 0)
    val ligne = rangee()
    ligne.addView(LogoView(c, this@entete).apply { layoutParams = LinearLayout.LayoutParams(px(28), px(32)) })
    ligne.addView(txt("screeno", 22f, Couleur.ENCRE, titre).apply { letterSpacing = -0.03f }, lp(-2, -2, debut = 8))
    addView(ligne, lp(0, -2, poids = 1f))
    addView(boutonRond(R.drawable.ic_aide, desc = "Aide").apply { setOnClickListener { surAide() } })
}

/** Un morceau du chemin « Réglages › Connexions › Point d'accès mobile et modem › Modem USB » (planches 06 et 11). */
fun Ui.chemin(avecInterrupteur: Boolean, sousTexteFinal: String? = null, apparition: Boolean = true): LinearLayout {
    val etapes = listOf(R.drawable.ic_reglages to "Réglages", R.drawable.ic_reseau to "Connexions", R.drawable.ic_partage to "Point d'accès mobile et modem", R.drawable.ic_usb to "Modem USB")
    return LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        etapes.forEachIndexed { i, (icone, nom) ->
            val final = i == etapes.lastIndex
            val ligne = FrameLayout(c).apply { clipChildren = false; minimumHeight = px(54) }
            if (!final) ligne.addView(View(c).apply { setBackgroundColor(Couleur.BLEU_100) }, flp(px(2), -1, Gravity.TOP or Gravity.START, haut = 40, bas = -14, debut = 19).also { it.height = ViewGroup.LayoutParams.MATCH_PARENT })
            val contenu = rangee().apply {
                minimumHeight = px(54)
                val boite = FrameLayout(c).apply {
                    background = forme(if (final) Couleur.BLEU else Couleur.BLEU_50, 14f)
                    addView(ic(icone, 22, if (final) Couleur.BLANC else Couleur.BLEU), flp(-2, -2, Gravity.CENTER))
                }
                addView(boite, lp(px(40), px(40)))
                val col = colonne()
                col.addView(txt(nom, 16f, Couleur.ENCRE, if (final) gras else moyen))
                if (final && sousTexteFinal != null) col.addView(txt(sousTexteFinal, 14f, Couleur.GRIS_600, texte), lp(-2, -2, haut = 2))
                addView(col, lp(0, -2, debut = 14, poids = 1f))
                if (final && avecInterrupteur) addView(Interrupteur(c, this@chemin, false, 1200), lp(-2, -2, debut = 8))
            }
            ligne.addView(contenu, FrameLayout.LayoutParams(-1, -2))
            addView(ligne, LinearLayout.LayoutParams(-1, -2))
            if (apparition) apparait(ligne, Ui.D[min(i + 1, 5)])
        }
    }
}

/** Ouvre l'écran des réglages « Point d'accès mobile et modem » ; à défaut, les réglages réseau, puis les réglages. */
fun ouvrirReglagesPartage(ctx: Context) {
    val essais = listOf(
        android.content.Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"),
        android.content.Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS),
        android.content.Intent(android.provider.Settings.ACTION_SETTINGS),
    )
    for (i in essais) {
        try { ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) { }
    }
}

// ======================================================================== 01 · Chargement

/** Le logo se dessine, le mot « screeno. » monte, une ligne citron balaie, « Connexion au PC par le câble… ». */
class EcranChargement(context: Context, private val ui: Ui) : FrameLayout(context) {
    init {
        background = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            colors = intArrayOf(Couleur.BLEU_500, Couleur.BLEU, Couleur.BLEU_700)
            gradientRadius = ui.dp(560)
            setGradientCenter(.5f, .38f)
        }
        val colonne = ui.colonne().apply { gravity = Gravity.CENTER_HORIZONTAL }
        val haut = ui.colonne().apply { gravity = Gravity.CENTER }
        haut.addView(LogoView(context, ui, LogoView.CHARGEMENT).apply { layoutParams = LinearLayout.LayoutParams(ui.px(168), ui.px(189)) })
        val mot = ui.titre("screeno", ".", "", 46f, Couleur.BLANC, Couleur.CITRON).apply { letterSpacing = -0.035f }
        haut.addView(mot, ui.lp(-2, -2, haut = 26))
        ui.apparait(mot, 1200)
        colonne.addView(haut, ui.lp(-1, 0, poids = 1f))

        val statut = ui.colonne().apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, 0, 0, ui.px(34)) }
        val ligne = FrameLayout(context).apply {
            background = ui.forme(Couleur.alpha(Color.WHITE, .2f), 4f)
            clipToOutline = true
        }
        val barre = View(context).apply { background = ui.forme(Couleur.CITRON, 4f) }
        ligne.addView(barre, FrameLayout.LayoutParams(ui.px(72), -1))
        statut.addView(ligne, ui.lp(ui.px(180), ui.px(4)))
        ui.boucle(barre, 1800, interp = PathInterpolator(.65f, 0f, .35f, 1f), allerRetour = true) { k -> barre.translationX = ui.dp(-72f + k * 252f) }
        statut.addView(ui.txt("Connexion au PC par le câble…", 16f, Couleur.alpha(Color.WHITE, .92f), ui.moyen), ui.lp(-2, -2, haut = 14))
        statut.addView(ui.txt("Open source · SOCAF", 13f, Couleur.alpha(Color.WHITE, .7f), ui.texte), ui.lp(-2, -2, haut = 14))
        ui.apparait(statut, 1500)
        colonne.addView(statut, LinearLayout.LayoutParams(-1, -2))
        addView(colonne, LayoutParams(-1, -1))
    }
}

// ======================================================================== 02-04 · Premier lancement

/** Une des trois étapes du premier lancement (barre d'avancement en haut, une scène dessinée, un titre, deux boutons). */
class EcranIntro(
    context: Context, private val ui: Ui, private val etape: Int,
    private val surSuivant: () -> Unit, private val surPasser: () -> Unit, private val surReglages: () -> Unit, private val surRevoir: () -> Unit,
) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        setBackgroundColor(Couleur.BLANC)
        addView(avancement(), ui.lp(-1, -2, haut = 6))
        val colonne = ui.colonne()
        val hauteurScene = min(380f, max(230f, ui.hauteurDp * .42f))
        colonne.addView(scene(hauteurScene), ui.lp(-1, ui.px(hauteurScene), haut = 4, bas = 18))

        val textes = ui.colonne().apply { setPadding(ui.px(24), 0, ui.px(24), ui.px(12)) }
        val num = ui.rangee()
        num.addView(ui.txt(etape.toString(), 17f, Couleur.BLANC, ui.titre).apply {
            gravity = Gravity.CENTER; background = ui.rond(Couleur.BLEU)
        }, ui.lp(ui.px(34), ui.px(34)))
        num.addView(ui.txt("sur 3", 15f, Couleur.BLEU, ui.gras).apply { letterSpacing = .02f }, ui.lp(-2, -2, debut = 10))
        textes.addView(num, ui.lp(-2, -2, bas = 12))
        ui.apparait(num, Ui.D[2])
        val (t, chapo) = when (etape) {
            1 -> ui.titre("Branchez le téléphone ", "au PC") to ui.txt("Avec son câble USB habituel, sur n'importe quel port de l'unité centrale.", 17f, Couleur.GRIS_600)
            2 -> ui.titre("Activez le ", "Modem USB") to ui.txt(ui.melange("Réglages › Connexions › Point d'accès mobile et modem › " to false, "Modem USB" to true, couleurGras = Couleur.ENCRE), 16f, Couleur.GRIS_600)
            else -> ui.titre("L'écran du PC ", "s'affiche ici") to ui.txt("Screeno trouve le PC tout seul. Pincez pour zoomer. Rien ne passe par Internet.", 17f, Couleur.GRIS_600)
        }
        textes.addView(t); ui.apparait(t, Ui.D[3])
        textes.addView(chapo, ui.lp(-2, -2, haut = 10)); ui.apparait(chapo, Ui.D[4])
        colonne.addView(textes, LayoutParams(-1, -2))
        val defile = ScrollView(context).apply { isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; isFillViewport = true; addView(colonne) }
        addView(defile, lp(0, 1f))

        val pied = ui.colonne().apply { setPadding(ui.px(24), ui.px(12), ui.px(24), ui.px(8)) }
        val (principal, secondaire) = when (etape) {
            1 -> Bouton(context, ui, "Suivant", Bouton.PLEIN, R.drawable.ic_fleche).apply { setOnClickListener { surSuivant() } } to
                Bouton(context, ui, "Passer", Bouton.DISCRET).apply { setOnClickListener { surPasser() } }
            2 -> Bouton(context, ui, "Ouvrir les réglages", Bouton.PLEIN, R.drawable.ic_externe).apply { setOnClickListener { surReglages() } } to
                Bouton(context, ui, "C'est déjà fait", Bouton.DISCRET).apply { setOnClickListener { surSuivant() } }
            else -> Bouton(context, ui, "Afficher mon PC", Bouton.PLEIN, R.drawable.ic_fleche).apply { setOnClickListener { surSuivant() } } to
                Bouton(context, ui, "Revoir les étapes", Bouton.DISCRET).apply { setOnClickListener { surRevoir() } }
        }
        pied.addView(principal, ui.lp(-1, -2))
        pied.addView(secondaire, ui.lp(-1, -2, haut = 10))
        ui.apparait(pied, Ui.D[5])
        addView(pied, LayoutParams(-1, -2))
    }

    private fun lp(@Suppress("UNUSED_PARAMETER") l: Int, poids: Float) = LayoutParams(-1, 0, poids)

    private fun avancement(): LinearLayout = LinearLayout(context).apply {
        setPadding(ui.px(24), 0, ui.px(24), 0)
        for (i in 1..3) {
            val seg = FrameLayout(context).apply { background = ui.forme(if (i < etape) Couleur.BLEU else Couleur.GRIS_100, 5f); clipToOutline = true }
            if (i == etape) {
                val plein = View(context).apply { setBackgroundColor(Couleur.BLEU); pivotX = 0f }
                seg.addView(plein, FrameLayout.LayoutParams(-1, -1))
                if (ui.anime) { plein.scaleX = 0f; plein.animate().scaleX(1f).setStartDelay(300).setDuration(1600).setInterpolator(Ui.SPRING).start() }
            }
            addView(seg, LayoutParams(0, ui.px(5), 1f).apply { if (i > 1) leftMargin = ui.px(6) })
        }
    }

    private fun scene(hauteur: Float): View {
        val s = SceneFond(context, ui)
        when (etape) {
            1 -> {
                s.addView(Etape1Dessin(context, ui), FrameLayout.LayoutParams(-1, -1))
                val puce = ui.puce("Écran cassé ? Pas grave.", R.drawable.ic_eclair, Couleur.BLANC).apply { elevation = ui.dp(4) }
                s.addView(puce, ui.flp(-2, -2, Gravity.TOP or Gravity.START, haut = 16, debut = min(150f, max(24f, ui.largeurDp - 230f))))
                ui.apparait(puce, Ui.D[3])
            }
            2 -> {
                val tel = FrameLayout(context).apply { background = ui.formeHaut(Couleur.ENCRE, 34f); setPadding(ui.px(10), ui.px(10), ui.px(10), 0); elevation = ui.dp(6) }
                val ecran = ui.colonne().apply { background = ui.formeHaut(Couleur.BLANC, 26f); setPadding(ui.px(16), ui.px(20), ui.px(16), 0) }
                val titre = ui.rangee()
                titre.addView(ui.ic(R.drawable.ic_retour, 18, Couleur.ENCRE))
                titre.addView(ui.txt("Point d'accès mobile et modem", 15f, Couleur.ENCRE, ui.gras), ui.lp(-2, -2, debut = 8))
                ecran.addView(titre, ui.lp(-1, -2, bas = 16))
                fun ligne(texte: String, gras: Boolean, choisie: Boolean, inter: Interrupteur): View = ui.rangee().apply {
                    setPadding(ui.px(if (choisie) 10 else 4), ui.px(12), ui.px(if (choisie) 10 else 4), ui.px(12))
                    if (choisie) background = ui.forme(Couleur.BLEU_50, 16f, Couleur.BLEU, 2f)
                    addView(ui.txt(texte, 14f, if (gras) Couleur.ENCRE else Couleur.GRIS_600, if (gras) ui.gras else ui.texte), ui.lp(0, -2, poids = 1f))
                    addView(inter, ui.lp(-2, -2))
                }
                ecran.addView(ligne("Point d'accès mobile", false, false, Interrupteur(context, ui, false)))
                ecran.addView(ligne("Modem Bluetooth", false, false, Interrupteur(context, ui, false)))
                val choisie = ligne("Modem USB", true, true, Interrupteur(context, ui, false, 1200))
                ecran.addView(choisie, ui.lp(-1, -2, haut = 6, debut = -6, fin = -6))
                ecran.addView(ui.txt("Partage la connexion du téléphone avec le PC par le câble.", 13f, Couleur.GRIS_600), ui.lp(-2, -2, haut = 12, debut = 4))
                tel.addView(ecran, FrameLayout.LayoutParams(-1, -1))
                val larg = ui.px(min(250f, ui.largeurDp - 100f))
                s.addView(tel, FrameLayout.LayoutParams(larg, ui.px(330), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = ui.px(min(50f, hauteur * .13f)) })
                ui.apparait(tel, 0)
            }
            else -> {
                val largeur = min(330f, ui.largeurDp - 48f)
                val cadre = FrameLayout(context).apply { background = ui.forme(Couleur.ENCRE, 30f); setPadding(ui.px(9), ui.px(9), ui.px(9), ui.px(9)); elevation = ui.dp(10); rotation = -4f }
                if (android.os.Build.VERSION.SDK_INT >= 28) cadre.outlineSpotShadowColor = Couleur.alpha(Couleur.BLEU, .8f)
                val pc = PcFictifView(context, ui).apply {
                    outlineProvider = object : android.view.ViewOutlineProvider() {
                        override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, ui.dp(20)) }
                    }
                    clipToOutline = true
                }
                cadre.addView(pc, FrameLayout.LayoutParams(-1, -2))
                s.addView(cadre, FrameLayout.LayoutParams(ui.px(largeur), -2, Gravity.CENTER))
                ui.apparait(cadre, 0)
                val direct = LinearLayout(context).apply {
                    orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = ui.forme(Couleur.ENCRE, 999f); setPadding(ui.px(14), 0, ui.px(14), 0); minimumHeight = ui.px(34); elevation = ui.dp(12)
                }
                direct.addView(Voyant(context, ui))
                direct.addView(ui.txt("Direct · par le câble", 14f, Couleur.BLANC, ui.moyen), ui.lp(-2, -2, debut = 4))
                s.addView(direct, ui.flp(-2, -2, Gravity.TOP or Gravity.START, haut = 62, debut = 40))
                ui.apparait(direct, Ui.D[2])
                val tourner = ui.puce("Tournez le téléphone", R.drawable.ic_tourner, Couleur.BLANC).apply { elevation = ui.dp(12) }
                s.addView(tourner, ui.flp(-2, -2, Gravity.BOTTOM or Gravity.END, bas = 56, fin = 34))
                ui.apparait(tourner, Ui.D[3])
            }
        }
        return s
    }

}

// ======================================================================== 05 · Recherche du PC

/** Un point du suivi : « fait » (citron), « en cours » (bleu avec halo), « à venir » (gris). */
private class PointSuivi(context: Context, private val ui: Ui, titre: String, private val icone: Int, dernier: Boolean) : FrameLayout(context) {
    companion object { const val AVENIR = 0; const val ENCOURS = 1; const val FAIT = 2 }
    private val cercle = FrameLayout(context)
    private val halo = View(context)
    private val image = ui.ic(icone, 18, Couleur.GRIS_600)
    private val libelle = ui.txt(titre, 17f, Couleur.GRIS_600, ui.moyen)
    private val sous = ui.txt("", 15f, Couleur.GRIS_600)
    private val traitPeinture = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Couleur.GRIS_100 }
    private val avecTrait = !dernier
    private var etatCourant = -1
    private var sousCourant: String? = "?"

    init {
        clipChildren = false
        setPadding(0, 0, 0, ui.px(16))
        setWillNotDraw(false)
        val rang = ui.rangee().apply { gravity = Gravity.TOP; clipChildren = false }
        val colIcone = FrameLayout(context).apply { clipChildren = false }
        halo.background = ui.rond(Couleur.BLEU_100)
        colIcone.addView(halo, FrameLayout.LayoutParams(ui.px(44), ui.px(44)).apply { leftMargin = ui.px(-6); topMargin = ui.px(-6) })
        cercle.addView(image, ui.flp(-2, -2, Gravity.CENTER))
        colIcone.addView(cercle, FrameLayout.LayoutParams(ui.px(32), ui.px(32)))
        rang.addView(colIcone, ui.lp(ui.px(32), ui.px(32)))
        val col = ui.colonne()
        col.addView(libelle, ui.lp(-2, -2, haut = 4))
        col.addView(sous, ui.lp(-2, -2, haut = 2))
        rang.addView(col, ui.lp(0, -2, debut = 14, poids = 1f))
        addView(rang, LayoutParams(-1, -2))
    }

    fun etat(e: Int, texteSous: String?) {
        if (e == etatCourant && texteSous == sousCourant) return
        etatCourant = e; sousCourant = texteSous
        val fait = e == FAIT
        cercle.background = ui.rond(when (e) { FAIT -> Couleur.CITRON; ENCOURS -> Couleur.BLEU; else -> Couleur.GRIS_100 })
        halo.visibility = if (e == ENCOURS) View.VISIBLE else View.INVISIBLE
        image.setImageResource(if (fait) R.drawable.ic_coche else icone)
        image.setColorFilter(when (e) { FAIT -> Couleur.ENCRE; ENCOURS -> Couleur.BLANC; else -> Couleur.GRIS_600 })
        libelle.setTextColor(if (e == AVENIR) Couleur.GRIS_600 else Couleur.ENCRE)
        libelle.typeface = if (e == AVENIR) ui.moyen else ui.gras
        sous.text = texteSous ?: ""
        sous.visibility = if (texteSous.isNullOrEmpty()) View.GONE else View.VISIBLE
        traitPeinture.color = if (fait) Couleur.CITRON else Couleur.GRIS_100
        invalidate()
    }

    override fun onDraw(cv: android.graphics.Canvas) {
        if (avecTrait) cv.drawRect(ui.dp(15), ui.dp(34), ui.dp(17), height - ui.dp(2), traitPeinture)
    }
}

/** Recherche du PC : dessin, chrono, suivi en 3 points, deux liens d'aide ; peut afficher la feuille « Modem USB pas activé ? ». */
class EcranRecherche(
    context: Context, private val ui: Ui, private val debutMs: Long,
    private val surAide: () -> Unit, private val surServeur: () -> Unit, private val surReglages: () -> Unit, private val surPc: (Pc) -> Unit,
) : FrameLayout(context) {
    private val titreVue = ui.titre("On cherche ", "votre PC", "", 30f)
    private val modem = PointSuivi(context, ui, "Modem USB activé", R.drawable.ic_usb, false)
    private val cherche = PointSuivi(context, ui, "Recherche de Screeno sur le PC", R.drawable.ic_loupe, false)
    private val ouvre = PointSuivi(context, ui, "Ouverture de l'écran", R.drawable.ic_ecran, true)
    private val cartes = ui.colonne()
    private val chrono = ui.puce("0:00", R.drawable.ic_horloge, Couleur.BLANC)
    private val chronoTexte: TextView = chrono.getChildAt(1) as TextView
    private val rythme = Handler(Looper.getMainLooper())
    private var cartesCle = ""
    private var titreCourant = -1
    private var feuille: View? = null
    private val tic = object : Runnable {
        override fun run() {
            val s = ((android.os.SystemClock.elapsedRealtime() - debutMs) / 1000).toInt().coerceAtLeast(0)
            chronoTexte.text = "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
            rythme.postDelayed(this, 500)
        }
    }

    init {
        setBackgroundColor(Couleur.BLANC)
        val racine = ui.colonne()
        racine.addView(ui.entete(surAide), LinearLayout.LayoutParams(-1, ui.px(60)))
        val colonne = ui.colonne()
        val heros = SceneFond(context, ui)
        heros.addView(RechercheDessin(context, ui), FrameLayout.LayoutParams(-1, -1).apply { topMargin = ui.px(26); bottomMargin = ui.px(16) })
        heros.addView(chrono, ui.flp(-2, -2, Gravity.TOP or Gravity.END, haut = 16, fin = 18))
        colonne.addView(heros, ui.lp(-1, ui.px(min(300f, max(210f, ui.hauteurDp * .33f)))))
        val textes = ui.colonne().apply { setPadding(ui.px(24), 0, ui.px(24), ui.px(12)); clipChildren = false; clipToPadding = false }
        textes.addView(titreVue, ui.lp(-2, -2, haut = 20))
        ui.apparait(titreVue, Ui.D[1])
        val suivi = ui.colonne().apply { clipChildren = false }
        suivi.addView(modem); suivi.addView(cherche); suivi.addView(ouvre)
        textes.addView(suivi, ui.lp(-1, -2, haut = 18))
        ui.apparait(suivi, Ui.D[2])
        textes.addView(cartes, ui.lp(-1, -2, haut = 4))
        colonne.addView(textes)
        val defile = ScrollView(context).apply { isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; isFillViewport = true; addView(colonne) }
        racine.addView(defile, LinearLayout.LayoutParams(-1, 0, 1f))

        val pied = ui.colonne().apply { setPadding(ui.px(24), ui.px(12), ui.px(24), ui.px(12)) }
        pied.addView(lienCarte(R.drawable.ic_usb, "Modem USB pas activé ?", "Le chemin exact dans Android") { ouvrirFeuille() })
        pied.addView(lienCarte(R.drawable.ic_ecran, "Screeno lancé sur le PC ?", "Installer ou démarrer le serveur") { surServeur() }, ui.lp(-1, -2, haut = 8))
        ui.apparait(pied, Ui.D[3])
        racine.addView(pied, LinearLayout.LayoutParams(-1, -2))
        addView(racine, LayoutParams(-1, -1))
        maj(emptyList(), emptyList(), false, false, null) { false }
    }

    private fun lienCarte(icone: Int, titre: String, sous: String, clic: () -> Unit): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        minimumHeight = ui.px(64)
        setPadding(ui.px(16), ui.px(10), ui.px(16), ui.px(10))
        background = ui.forme(Couleur.BLANC, 20f, Couleur.GRIS_100, 2f)
        isClickable = true; isFocusable = true
        setOnClickListener { clic() }
        val boite = FrameLayout(context).apply { background = ui.forme(Couleur.BLEU_50, 14f); addView(ui.ic(icone, 22, Couleur.BLEU), ui.flp(-2, -2, Gravity.CENTER)) }
        addView(boite, ui.lp(ui.px(40), ui.px(40)))
        val col = ui.colonne()
        col.addView(ui.txt(titre, 16f, Couleur.ENCRE, ui.gras))
        col.addView(ui.txt(sous, 14f, Couleur.GRIS_600), ui.lp(-2, -2, haut = 2))
        addView(col, ui.lp(0, -2, debut = 14, poids = 1f))
        addView(ui.ic(R.drawable.ic_chevron, 22, Couleur.GRIS_600))
    }

    /**
     * Met le suivi à jour. `montrerCartes` : liste les PC trouvés pour en choisir un (plusieurs PC, PC fermé à la main, appairage refusé).
     * `note` : petite ligne sous « Ouverture de l'écran » (appairage en cours, échec…).
     */
    fun maj(cartesUsb: List<CarteUsb>, pcs: List<Pc>, montrerCartes: Boolean, appairant: Boolean, note: String?, cleConnue: (Pc) -> Boolean) {
        val modemOk = cartesUsb.isNotEmpty()
        modem.etat(if (modemOk) PointSuivi.FAIT else PointSuivi.ENCOURS, if (modemOk) null else "Pas encore détecté : câble branché ?")
        cherche.etat(when { !modemOk -> PointSuivi.AVENIR; pcs.isEmpty() -> PointSuivi.ENCOURS; else -> PointSuivi.FAIT },
            if (modemOk && pcs.isEmpty()) "Par le câble uniquement, port $PORT_PAR_DEFAUT" else null)
        ouvre.etat(if (pcs.isNotEmpty() && (appairant || !montrerCartes || note != null)) PointSuivi.ENCOURS else PointSuivi.AVENIR, note)
        val titre = if (montrerCartes && pcs.isNotEmpty()) 1 else 0
        if (titre != titreCourant) {
            titreCourant = titre
            if (titre == 1) {
                val s = SpannableStringBuilder("Choisissez votre PC")
                s.setSpan(ForegroundColorSpan(Couleur.BLEU), 11, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                titreVue.tag = "stop"
                titreVue.text = s
            } else { titreVue.tag = null; ui.pointsQuiBougent(titreVue, SpannableStringBuilder("On cherche votre PC").also { it.setSpan(ForegroundColorSpan(Couleur.BLEU), 11, it.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }) }
        }
        val cle = if (montrerCartes) pcs.joinToString("|") { it.nom + it.adresse + cleConnue(it) } else ""
        if (cle != cartesCle) {
            cartesCle = cle
            cartes.removeAllViews()
            if (montrerCartes) pcs.forEach { pc ->
                val c = lienCarte(R.drawable.ic_ecran, pc.nom, pc.adresse + if (cleConnue(pc)) "" else " · première connexion : appairage automatique") { surPc(pc) }
                cartes.addView(c, ui.lp(-1, -2, haut = 8))
            }
        }
    }

    // ---- Feuille « Modem USB pas activé ? » (planche 06)
    fun ouvrirFeuille() {
        if (feuille != null) return
        val voile = View(context).apply { setBackgroundColor(Couleur.alpha(Couleur.BLEU_950, .55f)); isClickable = true; setOnClickListener { fermerFeuille() } }
        val conteneur = FrameLayout(context)
        conteneur.addView(voile, LayoutParams(-1, -1))
        val corps = ui.colonne().apply { setPadding(ui.px(24), ui.px(10), ui.px(24), ui.px(8)) }
        corps.addView(View(context).apply { background = ui.forme(Couleur.GRIS_300, 5f) }, ui.lp(ui.px(44), ui.px(5), bas = 18, grav = Gravity.CENTER_HORIZONTAL))
        corps.addView(ui.titre("Activer le ", "Modem USB", "", 26f))
        corps.addView(ui.txt("Le câble doit rester branché, sinon l'option est grisée.", 16f, Couleur.GRIS_600), ui.lp(-2, -2, haut = 6, bas = 16))
        corps.addView(ui.chemin(true))
        val autres = ui.txt(ui.melange("Autres Android : " to false, "Réseau et Internet › Point d'accès et partage de connexion › Partage via USB" to true, couleurGras = Couleur.ENCRE), 14f, Couleur.GRIS_600)
            .apply { background = ui.forme(Couleur.BLEU_50, 16f); setPadding(ui.px(14), ui.px(12), ui.px(14), ui.px(12)) }
        corps.addView(autres, ui.lp(-1, -2, haut = 12, bas = 14))
        ui.apparait(autres, Ui.D[5])
        corps.addView(Bouton(context, ui, "Ouvrir les réglages", Bouton.PLEIN, R.drawable.ic_externe).apply { setOnClickListener { surReglages() } }, ui.lp(-1, -2))
        corps.addView(Bouton(context, ui, "J'ai activé, chercher le PC", Bouton.DISCRET).apply { setOnClickListener { fermerFeuille() } }, ui.lp(-1, -2, haut = 4))
        val defile = object : ScrollView(context) {
            override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec((ui.hauteurDp * ui.d * .92f).toInt(), MeasureSpec.AT_MOST))
        }.apply { isVerticalScrollBarEnabled = false; background = ui.formeHaut(Couleur.BLANC, 32f); addView(corps) }
        conteneur.addView(defile, LayoutParams(-1, -2, Gravity.BOTTOM))
        addView(conteneur, LayoutParams(-1, -1))
        feuille = conteneur
        if (ui.anime) {
            voile.alpha = 0f; voile.animate().alpha(1f).setDuration(700).start()
            defile.post { defile.translationY = defile.height.toFloat(); defile.animate().translationY(0f).setStartDelay(150).setDuration(900).setInterpolator(Ui.SPRING).start() }
        }
    }

    /** Ferme la feuille ; renvoie vrai si elle était ouverte (utile pour le bouton « retour »). */
    fun fermerFeuille(): Boolean {
        val f = feuille ?: return false
        feuille = null
        if (ui.anime) f.animate().alpha(0f).setDuration(250).withEndAction { removeView(f) }.start() else removeView(f)
        return true
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); rythme.post(tic) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); rythme.removeCallbacks(tic) }
}

// ======================================================================== 07 · Appairage refusé

/** Le PC attend l'accord de l'utilisateur : touches Ctrl + Alt + S en grand, texte exact du serveur, astuce « écran cassé ». */
class EcranRefus(
    context: Context, private val ui: Ui, nomPc: String, aide: String,
    surAide: () -> Unit, surReessayer: () -> Unit, surPourquoi: () -> Unit,
) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        setBackgroundColor(Couleur.BLANC)
        addView(ui.entete(surAide), LayoutParams(-1, ui.px(60)))
        val colonne = ui.colonne()
        val scene = SceneFond(context, ui)
        val pcNom = ui.puce("$nomPc attend votre accord", R.drawable.ic_ecran, Couleur.BLANC).apply { elevation = ui.dp(4) }
        scene.addView(pcNom, ui.flp(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL, haut = 22))
        ui.apparait(pcNom, 0)
        val taille = ((ui.largeurDp - 8f - 4 * 10f - 2 * 14f) / 3f).toInt().coerceIn(56, 84)
        val touches = ui.rangee()
        fun plus() = ui.txt("+", 22f, Couleur.GRIS_600, ui.titre)
        touches.addView(ui.touche("Ctrl", false, taille, 0))
        touches.addView(plus(), ui.lp(-2, -2, debut = 10, fin = 10))
        touches.addView(ui.touche("Alt", false, taille, 1))
        touches.addView(plus(), ui.lp(-2, -2, debut = 10, fin = 10))
        touches.addView(ui.touche("S", true, taille, 2))
        scene.addView(touches, ui.flp(-2, -2, Gravity.CENTER, haut = 30))
        ui.apparait(touches, Ui.D[1])
        colonne.addView(scene, ui.lp(-1, ui.px(min(300f, max(220f, ui.hauteurDp * .33f)))))
        val textes = ui.colonne().apply { setPadding(ui.px(24), 0, ui.px(24), ui.px(12)) }
        val t = ui.titre("Autorisez ce téléphone ", "sur le PC", "", 30f)
        textes.addView(t, ui.lp(-2, -2, haut = 20)); ui.apparait(t, Ui.D[2])
        val citation = ui.txt(aide, 17f, Couleur.ENCRE, ui.moyen, 1.2f).apply {
            background = ui.forme(Couleur.BLEU_50, 20f, Couleur.BLEU_100, 2f); setPadding(ui.px(18), ui.px(16), ui.px(18), ui.px(16))
        }
        textes.addView(citation, ui.lp(-1, -2, haut = 16)); ui.apparait(citation, Ui.D[3])
        val astuce = ui.rangee().apply { gravity = Gravity.TOP }
        astuce.addView(ui.ic(R.drawable.ic_info, 22, Couleur.BLEU), ui.lp(ui.px(22), ui.px(22), haut = 1))
        astuce.addView(ui.txt("L'écran du PC est cassé ? Pas besoin de le voir : appuyez les 3 touches ensemble sur le clavier.", 15f, Couleur.GRIS_600, ui.texte, 1.15f), ui.lp(0, -2, debut = 12, poids = 1f))
        textes.addView(astuce, ui.lp(-1, -2, haut = 14)); ui.apparait(astuce, Ui.D[4])
        colonne.addView(textes)
        addView(ScrollView(context).apply { isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; isFillViewport = true; addView(colonne) }, LayoutParams(-1, 0, 1f))
        val pied = ui.colonne().apply { setPadding(ui.px(24), ui.px(12), ui.px(24), ui.px(8)) }
        pied.addView(Bouton(context, ui, "Réessayer", Bouton.PLEIN, R.drawable.ic_rejouer, iconeAvant = true).apply { setOnClickListener { surReessayer() } }, ui.lp(-1, -2))
        pied.addView(Bouton(context, ui, "Pourquoi cette étape ?", Bouton.DISCRET).apply { setOnClickListener { surPourquoi() } }, ui.lp(-1, -2, haut = 10))
        ui.apparait(pied, Ui.D[5])
        addView(pied, LayoutParams(-1, -2))
    }
}
