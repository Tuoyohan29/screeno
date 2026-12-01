package ci.socaf.screeno

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
            corriger(); invalidate()
            return true
        }
    })

    private val gestes = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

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
            corriger(); invalidate()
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
        canvas.drawBitmap(b, 0f, 0f, peinture)
        canvas.restore()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        zoom.onTouchEvent(e)
        gestes.onTouchEvent(e)
        return true
    }
}
