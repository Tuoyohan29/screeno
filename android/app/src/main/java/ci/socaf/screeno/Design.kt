package ci.socaf.screeno

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** Palette de la planche de design : Bleu Screeno, Citron signal, Encre, neutres bleutés. Pas de rouge. */
object Couleur {
    val BLEU = Color.parseColor("#2348FF")
    val BLEU_500 = Color.parseColor("#3C5CFF")
    val BLEU_700 = Color.parseColor("#1631B8")
    val BLEU_800 = Color.parseColor("#121A4D")
    val BLEU_950 = Color.parseColor("#070B26")
    val BLEU_100 = Color.parseColor("#DFE5FF")
    val BLEU_50 = Color.parseColor("#F0F3FF")
    val CITRON = Color.parseColor("#C8F53A")
    val ENCRE = Color.parseColor("#0A1033")
    val GRIS_600 = Color.parseColor("#545B73")
    val GRIS_300 = Color.parseColor("#CDD2DF")
    val GRIS_100 = Color.parseColor("#EEF0F5")
    val BLANC = Color.WHITE

    fun alpha(c: Int, a: Float) = Color.argb((a * 255).roundToInt().coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))
}

/** Boîte à outils de dessin : tailles en dp, polices, textes, boutons, puces, animations « spring ». Sans XML de mise en page. */
class Ui(val c: Context) {
    val d = c.resources.displayMetrics.density
    val largeurDp get() = c.resources.displayMetrics.widthPixels / d
    val hauteurDp get() = c.resources.displayMetrics.heightPixels / d

    fun dp(v: Number): Float = v.toFloat() * d
    fun px(v: Number): Int = (v.toFloat() * d).roundToInt()

    /** Faux si le téléphone demande « moins d'animations » : tout apparaît alors d'un coup, rien ne boucle. */
    val anime: Boolean get() = ValueAnimator.areAnimatorsEnabled()

    private fun police(res: Int, repli: Typeface): Typeface = cache.getOrPut(res) {
        try { c.resources.getFont(res) } catch (_: Exception) { repli }
    }
    val titre: Typeface get() = police(R.font.titre, Typeface.DEFAULT_BOLD)
    val texte: Typeface get() = police(R.font.texte, Typeface.DEFAULT)
    val moyen: Typeface get() = police(R.font.texte_moyen, Typeface.DEFAULT_BOLD)
    val gras: Typeface get() = police(R.font.texte_gras, Typeface.DEFAULT_BOLD)

    fun txt(t: CharSequence, sp: Float, couleur: Int, police: Typeface = texte, interligne: Float = 1.12f): TextView = TextView(c).apply {
        text = t
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(couleur)
        typeface = police
        includeFontPadding = false
        setLineSpacing(0f, interligne)
    }

    /** Titre en Bricolage 800 ; la partie `em` passe en bleu (comme `h2.titre em` des maquettes). */
    fun titre(avant: String, em: String, apres: String = "", sp: Float = 32f, couleur: Int = Couleur.ENCRE, emCouleur: Int = Couleur.BLEU): TextView {
        val s = SpannableStringBuilder(avant).append(em).append(apres)
        s.setSpan(ForegroundColorSpan(emCouleur), avant.length, avant.length + em.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return txt(s, sp, couleur, titre, 1.0f).apply { letterSpacing = -0.025f }
    }

    fun forme(couleur: Int, rayonDp: Float = 0f, trait: Int = 0, epDp: Float = 0f): GradientDrawable = GradientDrawable().apply {
        setColor(couleur)
        cornerRadius = dp(rayonDp)
        if (epDp > 0f) setStroke(px(epDp), trait)
    }

    fun formeHaut(couleur: Int, rayonDp: Float): GradientDrawable = GradientDrawable().apply {
        setColor(couleur)
        val r = dp(rayonDp)
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    }

    fun rond(couleur: Int): GradientDrawable = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(couleur) }

    fun ic(res: Int, tailleDp: Number, couleur: Int): ImageView = ImageView(c).apply {
        setImageResource(res)
        setColorFilter(couleur)
        layoutParams = LinearLayout.LayoutParams(px(tailleDp), px(tailleDp))
    }

    // ---- Paramètres de mise en page courts (tailles en dp)
    fun lp(l: Int, h: Int, haut: Number = 0, bas: Number = 0, debut: Number = 0, fin: Number = 0, poids: Float = 0f, grav: Int = -1) =
        LinearLayout.LayoutParams(l, h, poids).apply {
            setMargins(px(debut), px(haut), px(fin), px(bas))
            if (grav >= 0) gravity = grav
        }

    fun flp(l: Int, h: Int, grav: Int = Gravity.TOP or Gravity.START, haut: Number = 0, bas: Number = 0, debut: Number = 0, fin: Number = 0) =
        FrameLayout.LayoutParams(l, h, grav).apply { setMargins(px(debut), px(haut), px(fin), px(bas)) }

    /** « Puce » : pilule de 34 dp avec icône facultative. */
    fun puce(t: String, icone: Int? = null, fond: Int = Couleur.BLEU_50, couleurTexte: Int = Couleur.ENCRE, couleurIcone: Int = Couleur.BLEU,
             sp: Float = 14f, hauteurDp: Int = 34): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = forme(fond, 999f)
        setPadding(px(14), 0, px(14), 0)
        minimumHeight = px(hauteurDp)
        if (icone != null) addView(ic(icone, 16, couleurIcone).apply { (layoutParams as LinearLayout.LayoutParams).rightMargin = px(8) })
        addView(txt(t, sp, couleurTexte, moyen))
    }

    /** Titre de zone : rangée « puce + texte » prête à poser. */
    fun colonne(): LinearLayout = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    fun rangee(): LinearLayout = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    // ---- Animations (courbe « spring » de la planche : cubic-bezier(.22, 1, .36, 1))
    fun apparait(v: View, delaiMs: Long = 0L, dy: Float = 18f) {
        if (!anime) return
        v.alpha = 0f
        v.translationY = dp(dy)
        v.animate().alpha(1f).translationY(0f).setStartDelay(delaiMs).setDuration(900).setInterpolator(SPRING).start()
    }

    /** Boucle `f(0..1)` tant que la vue est affichée ; rien du tout en mode « animations réduites ». */
    fun boucle(v: View, dureeMs: Long, delaiMs: Long = 0, interp: android.view.animation.Interpolator? = null, allerRetour: Boolean = false, f: (Float) -> Unit) {
        if (!anime) return
        val a = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = dureeMs
            startDelay = delaiMs
            repeatCount = ValueAnimator.INFINITE
            repeatMode = if (allerRetour) ValueAnimator.REVERSE else ValueAnimator.RESTART
            interpolator = interp ?: android.view.animation.LinearInterpolator()
            addUpdateListener { f(it.animatedValue as Float) }
        }
        v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(x: View) { if (!a.isStarted) a.start() }
            override fun onViewDetachedFromWindow(x: View) { a.cancel() }
        })
        if (v.isAttachedToWindow) a.start()
    }

    /** Pulsation douce (le « respire » des maquettes) : grossit à 135 % en s'éclaircissant. */
    fun respire(v: View, delaiMs: Long = 0) {
        boucle(v, 2400, delaiMs) { k ->
            val s = kotlin.math.sin(Math.PI * k).toFloat()
            v.scaleX = 1f + .35f * s; v.scaleY = 1f + .35f * s; v.alpha = 1f - .65f * s
        }
    }

    companion object {
        val SPRING = PathInterpolator(.22f, 1f, .36f, 1f)
        val D = longArrayOf(0, 150, 300, 450, 600, 750)
        private val cache = HashMap<Int, Typeface>()
    }
}

/** Bouton en pilule : plein (bleu), citron, ou discret (texte bleu). Rétrécit un peu quand on appuie. */
class Bouton(context: Context, ui: Ui, libelle: String, val style: Int = PLEIN, icone: Int? = null, iconeAvant: Boolean = false) : LinearLayout(context) {
    companion object { const val PLEIN = 0; const val CITRON = 1; const val DISCRET = 2 }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        val haut = if (style == DISCRET) 48 else 58
        minimumHeight = ui.px(haut)
        val couleurTexte = when (style) { PLEIN -> Couleur.BLANC; CITRON -> Couleur.ENCRE; else -> Couleur.BLEU }
        when (style) {
            PLEIN -> {
                background = ui.forme(Couleur.BLEU, 999f)
                elevation = ui.dp(8)
                if (Build.VERSION.SDK_INT >= 28) outlineSpotShadowColor = Couleur.alpha(Couleur.BLEU, .8f)
            }
            CITRON -> background = ui.forme(Couleur.CITRON, 999f)
        }
        setPadding(ui.px(if (style == CITRON) 34 else 20), 0, ui.px(if (style == CITRON) 34 else 20), 0)
        val t = ui.txt(libelle, 17f, couleurTexte, if (style == DISCRET) ui.moyen else ui.gras)
        val i = icone?.let { ui.ic(it, 22, couleurTexte) }
        if (i != null && iconeAvant) addView(i, ui.lp(-2, -2, fin = 10))
        addView(t)
        if (i != null && !iconeAvant) addView(i, ui.lp(-2, -2, debut = 10))
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        animate().scaleX(if (pressed) .96f else 1f).scaleY(if (pressed) .96f else 1f).setDuration(if (pressed) 120 else 450).setInterpolator(Ui.SPRING).start()
    }
}

/** Rond de 44 dp (aide, retour). */
fun Ui.boutonRond(icone: Int, couleurIcone: Int = Couleur.ENCRE, fond: Int = Couleur.BLEU_50, desc: String): FrameLayout = FrameLayout(c).apply {
    background = rond(fond)
    isClickable = true
    isFocusable = true
    contentDescription = desc
    addView(ic(icone, 22, couleurIcone), flp(-2, -2, Gravity.CENTER))
    layoutParams = LinearLayout.LayoutParams(px(44), px(44))
}

/** Interrupteur d'Android dessiné ; s'allume tout seul après `allumeApresMs` si demandé. */
class Interrupteur(context: Context, private val ui: Ui, private var allume: Boolean = false, private val allumeApresMs: Long = -1) : View(context) {
    private var k = if (allume) 1f else 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        if (allumeApresMs >= 0) {
            if (ui.anime) {
                k = 0f
                ValueAnimator.ofFloat(0f, 1f).apply {
                    startDelay = allumeApresMs; duration = 600; interpolator = Ui.SPRING
                    addUpdateListener { k = it.animatedValue as Float; invalidate() }
                    doOnAttach(this@Interrupteur)
                }
            } else k = 1f
        }
    }

    private fun ValueAnimator.doOnAttach(v: View) {
        v.addOnAttachStateChangeListener(object : OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(x: View) { start() }
            override fun onViewDetachedFromWindow(x: View) { cancel() }
        })
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(ui.px(52), ui.px(32))

    override fun onDraw(cv: Canvas) {
        val r = height / 2f
        p.color = blend(Couleur.GRIS_300, Couleur.BLEU, k)
        cv.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p)
        p.color = Color.WHITE
        p.setShadowLayer(ui.dp(2), 0f, ui.dp(1), Color.argb(70, 0, 0, 0))
        cv.drawCircle(ui.dp(16) + ui.dp(20) * k, r, ui.dp(12), p)
        p.clearShadowLayer()
    }

    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt(),
    )
}

/** Petit point lumineux « en direct » (citron) ou bleu (reconnexion), avec son halo qui respire. */
class Voyant(context: Context, private val ui: Ui, var couleur: Int = Couleur.CITRON) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var k = 0f

    init {
        ui.boucle(this, 2400) { k = it; invalidate() }
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(ui.px(18), ui.px(18))

    fun colorer(c: Int) { couleur = c; invalidate() }

    override fun onDraw(cv: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val s = kotlin.math.sin(Math.PI * k).toFloat()
        if (couleur == Couleur.CITRON) { p.color = Couleur.alpha(couleur, .25f); cv.drawCircle(cx, cy, ui.dp(9), p) }
        p.color = Couleur.alpha(couleur, 1f - .65f * s)
        cv.drawCircle(cx, cy, ui.dp(5) * (1f + .35f * s), p)
        p.color = couleur
        cv.drawCircle(cx, cy, ui.dp(5), p)
    }
}

/** Trois barres de force du lien (1 à 3 allumées en citron). */
class BarresSignal(context: Context, private val ui: Ui) : View(context) {
    var niveau = 3
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(ui.px(15), ui.px(14))

    override fun onDraw(cv: Canvas) {
        val hs = floatArrayOf(5f, 9f, 14f)
        for (i in 0..2) {
            p.color = if (i < niveau) Couleur.CITRON else Couleur.alpha(Color.WHITE, .25f)
            val x = ui.dp(i * 5)
            cv.drawRoundRect(x, height - ui.dp(hs[i]), x + ui.dp(3), height.toFloat(), ui.dp(2), ui.dp(2), p)
        }
    }
}

/** Fond « scène » des étapes : bleu très clair, petits points, bas arrondi (48 dp). Les enfants sont coupés à cette forme. */
class SceneFond(context: Context, private val ui: Ui, private val rayonBasDp: Float = 48f) : FrameLayout(context) {
    private val fond = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Couleur.BLEU_50 }
    private val points = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Couleur.BLEU_100 }
    private val forme = Path()

    init { setWillNotDraw(false) }

    private fun fabriquerForme() {
        forme.reset()
        val r = ui.dp(rayonBasDp)
        forme.addRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r), Path.Direction.CW)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { fabriquerForme() }

    override fun onDraw(cv: Canvas) {
        cv.save(); cv.clipPath(forme)
        cv.drawPath(forme, fond)
        val pas = ui.dp(22)
        var y = pas / 2
        while (y < height) {
            var x = pas / 2
            while (x < width) { cv.drawCircle(x, y, ui.dp(1.5f), points); x += pas }
            y += pas
        }
        cv.restore()
    }

    override fun dispatchDraw(cv: Canvas) {
        cv.save(); cv.clipPath(forme)
        super.dispatchDraw(cv)
        cv.restore()
    }
}

/** Applique une police précise à un morceau de texte (Figtree gras dans une phrase en Figtree normal). */
class PoliceSpan(private val tf: Typeface, private val couleur: Int? = null) : android.text.style.MetricAffectingSpan() {
    override fun updateDrawState(p: android.text.TextPaint) { p.typeface = tf; couleur?.let { p.color = it } }
    override fun updateMeasureState(p: android.text.TextPaint) { p.typeface = tf }
}

/** Texte à morceaux gras (`**…**` ne sert pas ici : on passe des paires texte / gras). */
fun Ui.melange(vararg morceaux: Pair<String, Boolean>, couleurGras: Int? = null): SpannableStringBuilder {
    val s = SpannableStringBuilder()
    for ((t, g) in morceaux) {
        val d = s.length
        s.append(t)
        if (g) s.setSpan(PoliceSpan(gras, couleurGras), d, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return s
}
