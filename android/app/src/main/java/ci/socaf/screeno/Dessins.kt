package ci.socaf.screeno

import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.min

/** Le logo (repère 64 x 72) : un écran, le câble USB qui dessine un S, la prise citron. */
object Logo {
    const val L = 64f
    const val H = 72f

    val ecran = Path().apply {
        moveTo(13f, 3f); lineTo(51f, 3f)
        arcTo(RectF(41f, 3f, 61f, 23f), -90f, 90f); lineTo(61f, 29f)
        arcTo(RectF(41f, 19f, 61f, 39f), 0f, 90f); lineTo(13f, 39f)
        arcTo(RectF(3f, 19f, 23f, 39f), 90f, 90f); lineTo(3f, 13f)
        arcTo(RectF(3f, 3f, 23f, 23f), 180f, 90f); close()
    }
    val cable = Path().apply {
        moveTo(44f, 37f); lineTo(44f, 40.5f)
        cubicTo(44f, 45f, 40.5f, 48f, 36f, 48f); lineTo(22f, 48f)
        cubicTo(17f, 48f, 13f, 51.8f, 13f, 56.5f)
        cubicTo(13f, 61.2f, 17f, 65f, 22f, 65f); lineTo(36f, 65f)
    }
    val prise = RectF(36f, 59f, 52f, 71f)
    val longueurEcran = PathMeasure(ecran, false).length
    val longueurCable = PathMeasure(cable, false).length

    private val trait = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val plein = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Logo complet, dessiné dans le repère 64 x 72 (le canvas est déjà mis à l'échelle par l'appelant). */
    fun dessiner(cv: Canvas, couleur: Int, epaisseur: Float = 5.5f, priseCouleur: Int = Couleur.CITRON) {
        trait.color = couleur; trait.strokeWidth = epaisseur; trait.pathEffect = null
        cv.drawPath(ecran, trait)
        cv.drawPath(cable, trait)
        plein.color = priseCouleur
        cv.drawRoundRect(prise, 4f, 4f, plein)
    }
}

/** Base des dessins animés : un repère de `vw` x `vh`, mis à l'échelle et centré ; `t` en millisecondes depuis l'affichage. */
abstract class VueAnimee(context: Context, protected val ui: Ui, private val vw: Float, private val vh: Float) : View(context) {
    private val debut = SystemClock.uptimeMillis()
    protected val anime = ui.anime

    protected fun temps(): Float = if (anime) (SystemClock.uptimeMillis() - debut).toFloat() else 100_000f

    /** Progression « spring » de 0 à 1 entre `delai` et `delai + duree`. */
    protected fun prog(t: Float, delai: Float, duree: Float = 900f): Float = Ui.SPRING.getInterpolation(((t - delai) / duree).coerceIn(0f, 1f))

    /** Dessine `bloc` en fondu qui monte de 18 unités (le « apparait » des maquettes). */
    protected fun apparait(cv: Canvas, t: Float, delai: Float, bloc: () -> Unit) {
        val k = prog(t, delai)
        if (k <= 0f) return
        cv.save()
        cv.saveLayerAlpha(-60f, -60f, vw + 60f, vh + 60f, (255 * k).toInt())
        cv.translate(0f, 18f * (1f - k))
        bloc()
        cv.restore(); cv.restore()
    }

    abstract fun dessiner(cv: Canvas, t: Float)

    override fun onDraw(cv: Canvas) {
        val s = min(width / vw, height / vh)
        cv.save()
        cv.translate((width - vw * s) / 2f, (height - vh * s) / 2f)
        cv.scale(s, s)
        dessiner(cv, temps())
        cv.restore()
        if (anime) postInvalidateOnAnimation()
    }

    // Outils de pinceau partagés
    protected val pl = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val tr = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    protected fun rr(cv: Canvas, x: Float, y: Float, w: Float, h: Float, r: Float, couleur: Int) {
        pl.color = couleur; cv.drawRoundRect(x, y, x + w, y + h, r, r, pl)
    }

    /** Trace `chemin` jusqu'à la fraction `k` de sa longueur. */
    private val seg = Path()
    protected fun trace(cv: Canvas, chemin: Path, k: Float, couleur: Int, epaisseur: Float) {
        if (k <= 0f) return
        val pm = PathMeasure(chemin, false)
        seg.reset()
        pm.getSegment(0f, pm.length * k, seg, true)
        tr.color = couleur; tr.strokeWidth = epaisseur; tr.pathEffect = null
        cv.drawPath(seg, tr)
    }

    /** Point qui voyage le long du chemin, en boucle (citron cerclé d'encre). */
    private val pos = FloatArray(2)
    protected fun impulsion(cv: Canvas, chemin: Path, t: Float, debut: Float, duree: Float, rayon: Float, sens: Int = 1) {
        if (t < debut) return
        val k = ((t - debut) % duree) / duree
        val pm = PathMeasure(chemin, false)
        pm.getPosTan(pm.length * (if (sens > 0) k else 1f - k), pos, null)
        val a = when { k < .12f -> k / .12f; k > .88f -> (1f - k) / .12f; else -> 1f }
        pl.color = Couleur.alpha(Couleur.ENCRE, a); cv.drawCircle(pos[0], pos[1], rayon + 2f, pl)
        pl.color = Couleur.alpha(Couleur.CITRON, a); cv.drawCircle(pos[0], pos[1], rayon, pl)
    }
}

/** Le logo, en grand ou petit. Modes : fixe (en-têtes), chargement (il se dessine), reconnexion (câble en pointillés). */
class LogoView(context: Context, ui: Ui, private val mode: Int = FIXE, private val couleur: Int = Couleur.BLEU) : VueAnimee(context, ui, Logo.L, Logo.H) {
    companion object { const val FIXE = 0; const val CHARGEMENT = 1; const val RECONNEXION = 2 }

    private val pos2 = FloatArray(2)
    private val pmCable = PathMeasure(Logo.cable, false)

    override fun dessiner(cv: Canvas, t: Float) {
        when (mode) {
            FIXE -> Logo.dessiner(cv, couleur)
            CHARGEMENT -> chargement(cv, t)
            else -> reconnexion(cv, t)
        }
    }

    /** 01 : l'écran se dessine (200 ms, 1,8 s), l'écran s'allume en citron, le câble se dessine (900 ms), la prise apparaît (1,8 s), l'image remonte le câble. */
    private fun chargement(cv: Canvas, t: Float) {
        val blanc = Couleur.BLANC
        trace(cv, Logo.ecran, prog(t, 200f, 1800f), blanc, 5f)
        // L'écran s'allume : lueur citron qui respire à partir de 1 s
        if (t > 1000f) {
            val k = if (anime) kotlin.math.sin(Math.PI * (((t - 1000f) % 2600f) / 2600f)).toFloat() else 0f
            pl.color = Couleur.alpha(Couleur.CITRON, .9f * k)
            cv.drawRoundRect(8f, 8f, 56f, 34f, 6f, 6f, pl)
        }
        trace(cv, Logo.cable, prog(t, 900f, 1800f), blanc, 5f)
        val kp = prog(t, 1800f)
        if (kp > 0f) {
            cv.save(); cv.translate(0f, 18f * (1f - kp))
            pl.color = Couleur.alpha(Couleur.CITRON, kp)
            cv.drawRoundRect(Logo.prise, 4f, 4f, pl)
            cv.restore()
        }
        if (t >= 2000f) {
            val k = ((t - 2000f) % 2600f) / 2600f
            pmCable.getPosTan(pmCable.length * (1f - k), pos2, null)
            pl.color = Couleur.CITRON
            cv.drawCircle(pos2[0], pos2[1], 3f, pl)
        }
    }

    /** 10 : câble en pointillés, prise qui respire, impulsion qui remonte vers l'écran. */
    private fun reconnexion(cv: Canvas, t: Float) {
        tr.color = Couleur.alpha(Couleur.BLANC, .9f); tr.strokeWidth = 4.5f; tr.pathEffect = null
        cv.drawPath(Logo.ecran, tr)
        tr.pathEffect = DashPathEffect(floatArrayOf(3f, 5f), 0f)
        cv.drawPath(Logo.cable, tr)
        tr.pathEffect = null
        val s = if (anime) kotlin.math.sin(Math.PI * ((t % 2400f) / 2400f)).toFloat() else 0f
        val sc = 1f + .35f * s
        cv.save(); cv.scale(sc, sc, 44f, 65f)
        pl.color = Couleur.alpha(Couleur.CITRON, 1f - .65f * s)
        cv.drawRoundRect(Logo.prise, 4f, 4f, pl)
        cv.restore()
        if (anime) {
            val k = (t % 1800f) / 1800f
            pmCable.getPosTan(pmCable.length * (1f - k), pos2, null)
            pl.color = Couleur.CITRON
            cv.drawCircle(pos2[0], pos2[1], 2.8f, pl)
        }
    }
}

/** Étape 1 : PC à l'écran cassé, téléphone, câble qui se dessine et voit passer une impulsion. */
class Etape1Dessin(context: Context, ui: Ui) : VueAnimee(context, ui, 390f, 380f) {
    private val cable = Path().apply {
        moveTo(70f, 243f); cubicTo(70f, 313f, 110f, 343f, 190f, 347f); cubicTo(270f, 351f, 300f, 343f, 300f, 369f)
    }
    private val fissures = Path().apply {
        moveTo(226f, 104f); rLineTo(-26f, -34f); moveTo(226f, 104f); rLineTo(42f, -24f); moveTo(226f, 104f); rLineTo(-8f, 58f)
        moveTo(226f, 104f); rLineTo(60f, 30f); moveTo(226f, 104f); rLineTo(-56f, 22f); moveTo(200f, 70f); rLineTo(-14f, 2f)
        moveTo(268f, 80f); rLineTo(10f, 12f); moveTo(218f, 162f); rLineTo(-16f, 12f)
    }

    override fun dessiner(cv: Canvas, t: Float) {
        apparait(cv, t, 0f) {
            rr(cv, 104f, 44f, 228f, 146f, 16f, Couleur.ENCRE)
            rr(cv, 114f, 54f, 208f, 126f, 9f, Couleur.BLEU_800)
            tr.color = Couleur.alpha(Couleur.BLANC, .55f); tr.strokeWidth = 2f; tr.pathEffect = null
            cv.drawPath(fissures, tr)
            pl.color = Couleur.ENCRE; cv.drawRect(207f, 190f, 229f, 216f, pl)
            rr(cv, 176f, 214f, 84f, 9f, 4.5f, Couleur.ENCRE)
        }
        apparait(cv, t, 150f) {
            rr(cv, 30f, 112f, 62f, 168f, 14f, Couleur.BLEU_100)
            rr(cv, 32f, 114f, 58f, 164f, 12f, Couleur.BLANC)
            tr.color = Couleur.BLEU; tr.strokeWidth = 3f; cv.drawCircle(61f, 136f, 6f, tr.also { it.style = Paint.Style.STROKE })
            rr(cv, 46f, 236f, 12f, 7f, 2f, Couleur.BLEU_100)
            rr(cv, 64f, 236f, 12f, 7f, 2f, Couleur.BLEU)
            pl.color = Couleur.CITRON; cv.drawCircle(61f, 160f, 3f, pl)
        }
        apparait(cv, t, 300f) {
            cv.save(); cv.rotate(-8f, 300f, 300f)
            rr(cv, 266f, 236f, 70f, 128f, 14f, Couleur.BLEU)
            rr(cv, 272f, 246f, 58f, 104f, 8f, Couleur.BLANC)
            tr.color = Couleur.BLEU_100; tr.strokeWidth = 5f
            cv.drawLine(290f, 280f, 312f, 280f, tr); cv.drawLine(290f, 290f, 304f, 290f, tr)
            rr(cv, 283f, 306f, 36f, 24f, 5f, Couleur.BLEU_100)
            cv.restore()
        }
        trace(cv, cable, prog(t, 900f, 1800f), Couleur.ENCRE, 7f)
        impulsion(cv, cable, t, 2400f, 2800f, 5f)
    }
}

/** Écran 05 : le PC (point citron qui respire), le téléphone avec le logo, le câble entre les deux. */
class RechercheDessin(context: Context, ui: Ui) : VueAnimee(context, ui, 300f, 220f) {
    private val cable = Path().apply {
        moveTo(243f, 192f); cubicTo(243f, 214f, 203f, 216f, 163f, 206f); cubicTo(123f, 196f, 95f, 168f, 95f, 150f)
    }

    override fun dessiner(cv: Canvas, t: Float) {
        apparait(cv, t, 0f) {
            rr(cv, 20f, 30f, 150f, 96f, 14f, Couleur.ENCRE)
            rr(cv, 29f, 39f, 132f, 78f, 8f, Couleur.BLEU_800)
            pl.color = Couleur.ENCRE; cv.drawRect(84f, 126f, 106f, 144f, pl)
            rr(cv, 62f, 142f, 66f, 8f, 4f, Couleur.ENCRE)
            val s = if (anime) kotlin.math.sin(Math.PI * ((t % 2400f) / 2400f)).toFloat() else 0f
            pl.color = Couleur.alpha(Couleur.BLEU, 1f - .65f * s); cv.drawCircle(95f, 78f, 13f * (1f + .35f * s), pl)
            pl.color = Couleur.BLEU; cv.drawCircle(95f, 78f, 13f, pl)
            pl.color = Couleur.CITRON; cv.drawCircle(95f, 78f, 7f, pl)
        }
        apparait(cv, t, 150f) {
            rr(cv, 214f, 84f, 58f, 108f, 12f, Couleur.BLEU)
            rr(cv, 219f, 93f, 48f, 86f, 7f, Couleur.BLANC)
            cv.save(); cv.translate(228f, 120f); cv.scale(28f / 64f, 32f / 72f)
            Logo.dessiner(cv, Couleur.BLEU)
            cv.restore()
        }
        trace(cv, cable, prog(t, 600f, 1800f), Couleur.ENCRE, 6f)
        impulsion(cv, cable, t, 1600f, 2200f, 5.5f)
    }
}

/** Faux écran du PC (tableur, post-it, barre des tâches), proportionné à sa largeur : sert à l'étape 3. */
class PcFictifView(context: Context, private val ui: Ui) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(w: Int, h: Int) {
        val largeur = MeasureSpec.getSize(w)
        setMeasuredDimension(largeur, largeur * 9 / 16)
    }

    override fun onDraw(cv: Canvas) {
        val u = width / 100f
        val fond = android.graphics.LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(android.graphics.Color.parseColor("#1B2C7A"), android.graphics.Color.parseColor("#0E1A52"), Couleur.ENCRE), floatArrayOf(0f, .55f, 1f), android.graphics.Shader.TileMode.CLAMP)
        p.shader = fond; cv.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p); p.shader = null
        // fenêtre du tableur
        val fx = 7 * u; val fy = 6 * u; val fw = 70 * u; val fh = 40 * u
        for (i in 1..4) { p.color = Couleur.alpha(Couleur.ENCRE, .07f); val e = i * .7f * u; cv.drawRoundRect(fx - e, fy + 1.5f * u - e / 2, fx + fw + e, fy + fh + 1.5f * u + e, 1.2f * u + e, 1.2f * u + e, p) }
        p.color = Couleur.BLANC; cv.drawRoundRect(fx, fy, fx + fw, fy + fh, 1.2f * u, 1.2f * u, p)
        cv.save(); cv.clipRect(fx, fy, fx + fw, fy + fh)
        p.color = android.graphics.Color.parseColor("#F3F4F8"); cv.drawRect(fx, fy, fx + fw, fy + 4.4f * u, p)
        p.color = Couleur.GRIS_300
        for (i in 0..2) cv.drawCircle(fx + 1.6f * u + i * 2.1f * u + .6f * u, fy + 2.2f * u, .6f * u, p)
        txt.typeface = ui.moyen; txt.color = android.graphics.Color.parseColor("#1D2333"); txt.textSize = 1.7f * u
        cv.drawText("Ventes-novembre.xlsx", fx + 10 * u, fy + 2.8f * u, txt)
        val lignes = listOf(
            listOf("Client", "Qté", "Montant", "État"),
            listOf("Boutique Adjamé", "24", "312 000", "payé"), listOf("Pharmacie Riviera", "8", "96 500", "payé"),
            listOf("Maquis Le Bélier", "15", "147 000", "en cours"), listOf("Garage Yopougon", "3", "58 000", "payé"),
            listOf("Cabinet Plateau", "11", "203 400", "en cours"), listOf("Total", "61", "816 900", ""),
        )
        val col = floatArrayOf(0f, 22f, 38f, 54f); val colFin = floatArrayOf(22f, 38f, 54f, 70f)
        txt.textSize = 1.55f * u
        lignes.forEachIndexed { i, l ->
            val y = fy + 4.4f * u + i * 3.6f * u
            if (i == 0) { p.color = android.graphics.Color.parseColor("#F8F9FC"); cv.drawRect(fx, y, fx + fw, y + 3.6f * u, p) }
            p.color = Couleur.GRIS_100; cv.drawRect(fx, y + 3.45f * u, fx + fw, y + 3.6f * u, p)
            l.forEachIndexed { j, s ->
                txt.typeface = if (i == 0) ui.gras else ui.texte
                txt.color = if (s == "payé") android.graphics.Color.parseColor("#1A7F4B") else android.graphics.Color.parseColor("#1D2333")
                if (s == "payé") txt.typeface = ui.gras
                if (j == 0) { txt.textAlign = Paint.Align.LEFT; cv.drawText(s, fx + col[j] * u + 1.2f * u, y + 2.4f * u, txt) }
                else { txt.textAlign = Paint.Align.RIGHT; cv.drawText(s, fx + colFin[j - 1] * u + (colFin[j] - colFin[j - 1]) * u - 1.2f * u, y + 2.4f * u, txt) }
            }
        }
        txt.textAlign = Paint.Align.LEFT
        cv.restore()
        // post-it
        cv.save(); cv.rotate(2f, 88 * u, 30 * u)
        for (i in 1..3) { p.color = Couleur.alpha(Couleur.ENCRE, .08f); val e = i * .5f * u; cv.drawRoundRect(75 * u - e, 22 * u, 97 * u + e, 37 * u + 1.2f * u + e, 1.2f * u, 1.2f * u, p) }
        p.color = android.graphics.Color.parseColor("#FFF6C9"); cv.drawRoundRect(75 * u, 22 * u, 97 * u, 37 * u, 1.2f * u, 1.2f * u, p)
        txt.typeface = ui.moyen; txt.color = android.graphics.Color.parseColor("#1D2333"); txt.textSize = 1.7f * u
        cv.drawText("Appeler le", 77 * u, 27.2f * u, txt); cv.drawText("fournisseur", 77 * u, 29.9f * u, txt); cv.drawText("avant 16 h", 77 * u, 32.6f * u, txt)
        cv.restore()
        // barre des tâches
        p.color = Couleur.alpha(Couleur.BLEU_950, .82f); cv.drawRect(0f, height - 5.2f * u, width.toFloat(), height.toFloat(), p)
        val cs = intArrayOf(Couleur.alpha(Couleur.BLANC, .28f), Couleur.BLEU_500, android.graphics.Color.parseColor("#2BB673"), Couleur.alpha(Couleur.BLANC, .28f))
        for (i in 0..3) { p.color = cs[i]; val x = 50 * u - 7.6f * u + i * 4.4f * u; cv.drawRoundRect(x, height - 4f * u, x + 2.8f * u, height - 1.2f * u, .8f * u, .8f * u, p) }
        txt.color = Couleur.BLANC; txt.textSize = 1.6f * u; txt.textAlign = Paint.Align.RIGHT; cv.drawText("14:32", 98 * u, height - 1.9f * u, txt); txt.textAlign = Paint.Align.LEFT
        // curseur
        cv.save(); cv.translate(52 * u, 30 * u); cv.scale(2.6f * u / 20f, 2.6f * u / 20f)
        val cur = Path().apply { moveTo(2f, 2f); lineTo(2f, 23f); lineTo(8f, 17f); lineTo(12f, 26f); lineTo(16f, 24f); lineTo(12f, 15.5f); lineTo(20f, 15.5f); close() }
        p.color = Couleur.BLANC; cv.drawPath(cur, p)
        tr.color = Couleur.ENCRE; tr.strokeWidth = 1.6f; tr.style = Paint.Style.STROKE; cv.drawPath(cur, tr)
        cv.restore()
    }

    private val tr = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
}

/** Les trois pictogrammes de l'aide gestes (écran 09) : deux doigts, un doigt qui glisse, double-tap. */
class GesteView(context: Context, private val ui: Ui, private val geste: Int) : View(context) {
    private val pl = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Couleur.CITRON }
    private val tr = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Couleur.BLANC }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(ui.px(76), ui.px(64))

    override fun onDraw(cv: Canvas) {
        val s = ui.d
        cv.scale(s, s)
        tr.strokeWidth = 3f; tr.pathEffect = null; tr.color = Couleur.BLANC
        when (geste) {
            0 -> {
                cv.drawCircle(28f, 36f, 9f, pl); cv.drawCircle(48f, 28f, 9f, pl)
                val a = Path().apply { moveTo(20f, 44f); lineTo(10f, 54f); moveTo(10f, 54f); rLineTo(8f, 0f); moveTo(10f, 54f); rLineTo(0f, -8f)
                    moveTo(56f, 20f); lineTo(66f, 10f); moveTo(66f, 10f); rLineTo(-8f, 0f); moveTo(66f, 10f); rLineTo(0f, 8f) }
                cv.drawPath(a, tr)
            }
            1 -> {
                cv.drawCircle(30f, 32f, 9f, pl)
                val a = Path().apply { moveTo(44f, 32f); rLineTo(24f, 0f); moveTo(68f, 32f); rLineTo(-7f, -7f); moveTo(68f, 32f); rLineTo(-7f, 7f); moveTo(16f, 32f); lineTo(8f, 32f) }
                cv.drawPath(a, tr)
            }
            else -> {
                cv.drawCircle(38f, 34f, 9f, pl)
                tr.strokeWidth = 2.5f; tr.pathEffect = DashPathEffect(floatArrayOf(4f, 5f), 0f); cv.drawCircle(38f, 34f, 17f, tr)
                tr.strokeWidth = 2f; tr.color = Couleur.alpha(Couleur.BLANC, .45f); tr.pathEffect = DashPathEffect(floatArrayOf(3f, 6f), 0f); cv.drawCircle(38f, 34f, 26f, tr)
            }
        }
    }
}

/** Une touche de clavier en relief (Ctrl, Alt, S) qui s'enfonce l'une après l'autre en boucle (cycle de 3,6 s). */
class ToucheView(context: Context, private val ui: Ui, private val libelle: String, private val grand: Boolean, private val tailleDp: Int, rang: Int) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ui.titre; color = if (grand) Couleur.BLANC else Couleur.ENCRE; textAlign = Paint.Align.CENTER
        textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, if (grand) 32f else 24f, context.resources.displayMetrics)
        letterSpacing = -0.02f
    }
    private var appui = 0f

    init {
        ui.boucle(this, 3600, 250L * rang) { k ->
            appui = when { k < .12f -> k / .12f; k < .20f -> 1f; k < .30f -> 1f - (k - .20f) / .10f; else -> 0f }
            invalidate()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val largeur = maxOf(ui.px(tailleDp), (t.measureText(libelle) + ui.dp(28)).toInt())
        setMeasuredDimension(largeur, ui.px(tailleDp + 8))
    }

    override fun onDraw(cv: Canvas) {
        val r = ui.dp(20); val d = appui * ui.dp(6)
        val bas = height - ui.dp(8)
        p.style = Paint.Style.FILL
        p.color = if (grand) Couleur.BLEU_700 else Couleur.BLEU_100
        cv.drawRoundRect(0f, ui.dp(8), width.toFloat(), height.toFloat(), r, r, p)
        p.color = if (grand) Couleur.BLEU else Couleur.BLANC
        cv.drawRoundRect(0f, d, width.toFloat(), bas + d, r, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = ui.dp(2); p.color = if (grand) Couleur.BLEU_500 else Couleur.BLEU_100
        cv.drawRoundRect(ui.dp(1), d + ui.dp(1), width - ui.dp(1), bas + d - ui.dp(1), r, r, p)
        val milieu = d + bas / 2f
        cv.drawText(libelle, width / 2f, milieu - (t.ascent() + t.descent()) / 2f, t)
    }
}

fun Ui.touche(libelle: String, grand: Boolean, tailleDp: Int, rang: Int): View = ToucheView(c, this, libelle, grand, tailleDp, rang)

/** Texte à points de suspension qui apparaissent un à un (« On cherche votre PC… »). */
fun Ui.pointsQuiBougent(v: TextView, base: CharSequence) {
    val fixe = if (base is android.text.Spanned) base else android.text.SpannableString(base)
    fun dessiner(n: Int) {
        val s = SpannableStringBuilder(fixe).append("...")
        if (n < 3) s.setSpan(ForegroundColorSpan(0x00000000), fixe.length + n, fixe.length + 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        v.text = s
    }
    if (!anime) { v.text = SpannableStringBuilder(fixe).append("…"); return }
    dessiner(0)
    var dernier = -1
    boucle(v, 1600) { k ->
        if (v.tag == "stop") return@boucle
        val n = (k * 4).toInt().coerceAtMost(3)
        if (n != dernier) { dernier = n; dessiner(n) }
    }
}

