package ci.socaf.screeno

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

/**
 * Affiche l'image du PC. Zoom à deux doigts, déplacement au doigt, double tap = zoom / retour.
 * Au départ l'image tient en entier dans l'écran (échelle « ajustée »).
 */
class ZoomView(context: Context) : View(context) {
    private var image: Bitmap? = null
    private var echelle = 1f
    private var tx = 0f
    private var ty = 0f
    private var ajustee = 1f
    private var largeurImage = 0
    private var hauteurImage = 0
    private var utilisateurAZoome = false
    private val peinture = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Appelé à chaque changement de zoom (100 = image entière dans l'écran). */
    var surZoom: ((Int) -> Unit)? = null
    /** Appelé quand un doigt se pose : la barre du haut réapparaît. */
    var surToucher: (() -> Unit)? = null

    // Connexion perdue : dernière image floutée (réduite puis agrandie) et assombrie.
    private var floue: Bitmap? = null
    private var perdue = false
    private val peintureFloue = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        val m = ColorMatrix().apply { setSaturation(0.3f) }
        m.postConcat(ColorMatrix(floatArrayOf(.55f, 0f, 0f, 0f, 0f, 0f, .55f, 0f, 0f, 0f, 0f, 0f, .55f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
        colorFilter = ColorMatrixColorFilter(m)
    }

    fun pourcent(): Int = if (ajustee <= 0f) 100 else Math.round(echelle / ajustee * 100f)

    private fun annoncerZoom() { surZoom?.invoke(pourcent()) }

    /** Boutons − et + de la barre : zoom au centre de l'écran. */
    fun zoomerDe(facteur: Float) {
        if (largeurImage == 0) return
        utilisateurAZoome = true
        appliquerEchelle((echelle * facteur).coerceIn(ajustee, echelleMax()), width / 2f, height / 2f)
        if (echelle <= ajustee * 1.001f) { utilisateurAZoome = false; echelle = ajustee; centrer() }
        corriger(); invalidate(); annoncerZoom()
    }

    /** Active ou coupe l'effet « connexion perdue » sur la dernière image. */
    fun perdu(actif: Boolean) {
        if (actif == perdue) return
        perdue = actif
        floue = if (actif) image?.let { b ->
            try { Bitmap.createScaledBitmap(b, maxOf(1, b.width / 12), maxOf(1, b.height / 12), true) } catch (_: Exception) { null }
        } else null
        invalidate()
    }

    private var dernierFocusX = 0f
    private var dernierFocusY = 0f

    private val zoom = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean {
            dernierFocusX = d.focusX; dernierFocusY = d.focusY
            return true
        }

        override fun onScale(d: ScaleGestureDetector): Boolean {
            val nouvelle = (echelle * d.scaleFactor).coerceIn(ajustee, echelleMax())
            appliquerEchelle(nouvelle, d.focusX, d.focusY)
            // Les deux doigts qui glissent ensemble déplacent aussi l'image.
            tx += d.focusX - dernierFocusX
            ty += d.focusY - dernierFocusY
            dernierFocusX = d.focusX; dernierFocusY = d.focusY
            utilisateurAZoome = true
            corriger(); invalidate(); annoncerZoom()
            return true
        }
    })

    private val gestes = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { surToucher?.invoke(); return true }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (zoom.isInProgress) return false
            tx -= dx; ty -= dy
            corriger(); invalidate()
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (echelle > ajustee * 1.2f) {
                utilisateurAZoome = false
                echelle = ajustee; centrer()
            } else {
                // Zoom lisible : au moins 1 pixel écran par pixel du PC, ou 2,5 fois l'ajustement.
                val cible = maxOf(ajustee * 2.5f, 1f).coerceAtMost(echelleMax())
                appliquerEchelle(cible, e.x, e.y)
                utilisateurAZoome = true
            }
            corriger(); invalidate(); annoncerZoom()
            return true
        }
    })

    private fun echelleMax() = maxOf(ajustee * 10f, 4f)

    private fun appliquerEchelle(nouvelle: Float, fx: Float, fy: Float) {
        val r = nouvelle / echelle
        tx = fx - (fx - tx) * r
        ty = fy - (fy - ty) * r
        echelle = nouvelle
    }

    private fun centrer() {
        tx = (width - largeurImage * echelle) / 2f
        ty = (height - hauteurImage * echelle) / 2f
    }

    /** Garde l'image dans l'écran : centrée si plus petite, sans bord vide si plus grande. */
    private fun corriger() {
        val l = largeurImage * echelle
        val h = hauteurImage * echelle
        tx = if (l <= width) (width - l) / 2f else tx.coerceIn(width - l, 0f)
        ty = if (h <= height) (height - h) / 2f else ty.coerceIn(height - h, 0f)
    }

    private fun recalculerAjustement() {
        if (largeurImage == 0 || width == 0) return
        val nouvelle = minOf(width.toFloat() / largeurImage, height.toFloat() / hauteurImage)
        if (!utilisateurAZoome || echelle < nouvelle) { ajustee = nouvelle; echelle = nouvelle; centrer() }
        else ajustee = nouvelle
        corriger()
    }

    fun afficher(b: Bitmap) {
        if (perdue) perdu(false)
        val changee = b.width != largeurImage || b.height != hauteurImage
        image = b
        if (changee) {
            largeurImage = b.width; hauteurImage = b.height
            utilisateurAZoome = false
            recalculerAjustement()
        }
        invalidate()
    }

    fun effacer() { image = null; largeurImage = 0; hauteurImage = 0; utilisateurAZoome = false; invalidate() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        recalculerAjustement()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        val b = image ?: return
        canvas.save()
        canvas.translate(tx, ty)
        canvas.scale(echelle, echelle)
        val f = floue
        if (perdue && f != null) {
            canvas.scale(b.width.toFloat() / f.width, b.height.toFloat() / f.height)
            canvas.drawBitmap(f, 0f, 0f, peintureFloue)
        } else canvas.drawBitmap(b, 0f, 0f, if (perdue) peintureFloue else peinture)
        canvas.restore()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        zoom.onTouchEvent(e)
        gestes.onTouchEvent(e)
        return true
    }
}
