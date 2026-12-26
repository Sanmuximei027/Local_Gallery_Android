package com.example.localgallery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils.blendARGB
import androidx.core.graphics.PathParser

// Six subjects × three rendering techniques × two compositions. For each query the
// pool contains 5 matching subjects, 10 matching techniques and 1 matching both.
internal object DinoSamples {
    val queries = List(6) { DinoSample(it, it % 3, it / 3) }
    val candidates = List(36) { DinoSample(it / 6, it / 2 % 3, it % 2) } - queries.toSet()
}

internal data class DinoSample(val content: Int, val style: Int, val variant: Int) {
    fun draw(): Bitmap = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).also {
        Illustration(Canvas(it), this).draw()
    }
}

private class Illustration(private val page: Canvas, private val sample: DinoSample) {
    private val alt = sample.variant == 1
    private val style = sample.style
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val ink = 0xff26203c.toInt()
    private val white = 0xfffffbec.toInt()
    private val peach = 0xffffddca.toInt()
    private val gold = 0xffffcb56.toInt()
    // Change the palette with the composition, never with the rendering technique.
    private val palette = (sample.content + sample.variant) % 3
    private val main = intArrayOf(0x5377bd, 0xb54467, 0x32838d)[palette] or Color.BLACK
    private val accent = intArrayOf(0xfa727b, 0x77d0bf, 0xff955a)[palette] or Color.BLACK
    private val dark = blendARGB(main, ink, .57f)
    private val sky = blendARGB(main, white, .76f)

    fun draw() {
        page.scale(2f, 2f)
        page.drawColor(sky)
        if (alt) page.scale(-1f, 1f, 160f, 160f)
        when (sample.content) {
            0 -> portrait()
            1 -> cat()
            2 -> shrine()
            3 -> wizard()
            4 -> city()
            5 -> robot()
        }
    }

    private fun path(color: Int, svg: String) = paint(color, requireNotNull(PathParser.createPathFromPathData(svg)))
    private fun oval(color: Int, x: Int, y: Int, w: Int, h: Int = w) = paint(color, Path().apply {
        addOval((x - w).toFloat(), (y - h).toFloat(), (x + w).toFloat(), (y + h).toFloat(), Path.Direction.CW)
    })

    // Cel shadows with bold contours, fine hatched pen drawings, or soft lineless gradients.
    private fun paint(color: Int, shape: Path) {
        val bounds = RectF().also { shape.computeBounds(it, true) }
        val shadow = blendARGB(color, ink, .27f)
        if (color != 0) {
            brush.style = Paint.Style.FILL
            brush.color = if (style == 1) blendARGB(color, white, .53f) else color
            if (style == 2) brush.shader = LinearGradient(bounds.left, bounds.top, bounds.right, bounds.bottom,
                blendARGB(color, white, .26f), shadow, Shader.TileMode.CLAMP)
            page.drawPath(shape, brush)
            brush.shader = null
            if (style != 2 && bounds.height() > 12) {
                page.save()
                page.clipPath(shape)
                brush.color = shadow
                if (style == 0) page.drawRect(bounds.left, bounds.centerY() + bounds.height() * .21f,
                    bounds.right, bounds.bottom, brush)
                else {
                    brush.strokeWidth = .85f
                    for (i in bounds.left.toInt()..(bounds.right + bounds.height()).toInt() step 5)
                        page.drawLine(i.toFloat(), bounds.top, i - bounds.height(), bounds.bottom, brush)
                }
                page.restore()
            }
        }
        if (color == 0 || style != 2) {
            brush.style = Paint.Style.STROKE
            brush.color = ink
            brush.strokeWidth = when (style) { 0 -> 3.4f; 1 -> 1.25f; else -> 2f }
            page.drawPath(shape, brush)
        }
    }

    private fun pair(block: () -> Unit) {
        block()
        page.save()
        page.scale(-1f, 1f, 160f, 160f)
        block()
        page.restore()
    }

    private fun portrait() {
        if (alt) pair { oval(main, 68, 97, 55, 53) }
        path(main, if (alt) "M43 176 Q25 14 160 18 Q288 8 271 176 L316 297 Q160 354 6 304Z"
            else "M40 151 Q26 22 160 20 Q295 20 280 164 Q300 259 160 256 Q25 260 40 151Z")
        path(dark, "M26 329 Q39 253 160 251 Q281 253 294 329Z")
        path(peach, "M136 206 H184 V262 L160 300 L136 262Z")
        oval(peach, 160, 145, 99, 100)
        pair {
            path(white, "M136 250 L74 262 L135 305 L160 292Z")
            path(accent, "M160 293 L116 279 L111 318Z")
            oval(white, 114, 161, 22, 24)
            oval(ink, 117, 159, 16, 23)
            oval(accent, 117, 172, 11, 8)
            oval(white, 110, 149, 5)
            path(ink, "M83 131 Q101 142 119 134 Q135 135 140 153 Q119 129 91 149Z")
            path(0, "M85 188 l-4 8 M94 188 l-4 8 M103 188 l-4 8")
        }
        path(0, if (alt) "M143 208 Q160 234 177 208Z" else "M150 211 Q160 217 170 211")
        path(main, "M48 204 Q0 25 158 20 Q309 22 265 209 L221 82 L205 126 L178 71 L158 133 L136 81 Q89 142 70 124Z")
        path(0, "M125 47 Q84 58 67 99 M209 46 Q245 63 256 109")
        path(accent, "M84 77 L28 85 L39 28 L84 67 L119 15 L144 65Z")
        oval(gold, 85, 69, 12)
    }

    private fun cat() {
        oval(white, 160, 271, 137, 27)
        path(main, if (alt) "M197 258 C346 272 282 114 269 187 Q269 223 196 231Z"
            else "M209 263 C320 229 297 58 249 99 C218 124 318 146 181 234Z")
        oval(main, 156, 210, if (alt) 108 else 75, 68)
        oval(white, 153, 220, 46, 49)
        if (alt) page.translate(-22f, 25f)
        path(main, "M55 129 L49 30 L114 67 Q159 57 196 69 L252 31 L244 131 Q267 190 149 196 Q34 190 55 129Z")
        path(peach, "M65 54 L102 80 L68 100Z M236 57 L233 102 L208 79Z")
        if (alt) path(0, "M81 134 Q103 151 123 134 M174 134 Q195 151 216 134")
        else for (x in listOf(102, 196)) { oval(ink, x, 132, 11, 16); oval(white, x - 2, 125, 4) }
        path(0, "M144 155 Q149 164 154 155Z M149 162 Q136 177 128 163 M149 162 Q159 178 170 163")
        path(0, "M86 159 L26 149 M81 167 L31 177 M216 159 L272 149 M216 167 L270 177")
        if (!alt) { path(accent, "M87 192 Q150 211 212 192 L210 211 Q150 227 88 211Z"); oval(gold, 150, 220, 15) }
        else page.translate(22f, -25f)
        pair { oval(white, 119, 267, 26, 15) }
    }

    private fun shrine() {
        oval(gold, if (alt) 212 else 70, 78, 49)
        path(main, "M-10 211 L84 104 L107 121 L179 44 L309 195 L330 167 V330 H-10Z")
        path(white, "M125 102 L179 44 L226 99 L189 79 L168 97 L163 76Z")
        path(dark, "M-8 184 Q82 212 156 242 Q246 187 328 165 V338 H-8Z")
        path(peach, "M33 330 L148 226 L177 226 L303 330Z")
        if (alt) page.scale(.77f, .77f, 160f, 240f)
        pair { path(accent, "M65 91 H88 L85 265 H56Z"); path(ink, "M55 238 H86 V270 H54Z") }
        path(accent, "M32 75 Q160 103 288 75 L278 101 Q160 124 42 101Z M40 135 H280 V150 H40Z")
        path(ink, "M14 59 Q160 89 306 59 L295 80 Q160 109 25 80Z")
        path(gold, "M146 102 H174 V141 H146Z")
        path(0, "M82 152 Q160 198 238 152 M125 169 v18 M194 169 v18")
    }

    private fun wizard() {
        oval(gold, 91, 93, 68)
        oval(sky, 117, 69, 66)
        if (alt) page.rotate(19f, 160f, 160f)
        path(dark, "M116 114 Q113 182 31 234 Q153 268 205 185 L196 106Z")
        path(peach, if (alt) "M140 202 L113 241 L60 233 L116 259 L166 209Z M164 205 L199 265 L213 266 L188 200Z"
            else "M136 212 L119 285 H137 L163 216Z M166 211 L179 285 H199 L192 210Z")
        path(peach, "M144 143 L76 173 L73 190 L147 165Z M172 143 L239 108 L246 126 L192 169Z")
        path(accent, "M135 131 L191 131 L180 168 L232 221 Q158 242 92 218 L143 168Z")
        path(dark, "M138 157 H185 V172 H138Z")
        oval(gold, 162, 165, 9)
        oval(peach, 160, 101, 43, 39)
        pair { oval(ink, 144, 107, 5, 9); oval(white, 144, 105, 2) }
        path(main, "M113 118 L106 69 H211 L202 122 L175 82 L149 98 L154 84Z")
        path(dark, "M67 82 L121 52 L157 7 L208 67 L246 91Z")
        path(gold, "M223 175 L254 69 L259 73 L230 179Z M254 22 L265 45 L291 52 L268 70 L269 95 L249 77 L220 85 L234 58 L221 34 L247 44Z")
    }

    private fun city() {
        oval(gold, if (alt) 233 else 125, 102, 64)
        for (i in 0..7) {
            val h = 75 + (i * 43 + sample.variant * 57) % 128
            path(if (i % 2 == 0) dark else main, "M${40*i} $h h40 V320 h-40Z")
            for (y in h + 12..312 step 22) for (x in listOf(8, 24))
                if ((x + y + i) % 3 != 0) path(gold, "M${40*i+x} $y h8 v10 h-8Z")
        }
        path(dark, "M-10 249 L330 216 V330 H-10Z M49 30 H58 V320 H49Z M22 56 H85 V64 H22Z")
        path(0, "M-5 39 L23 56 Q163 153 337 82 M-8 20 L83 56 Q185 124 334 66")
        if (alt) page.translate(-47f, 19f)
        path(accent, "M68 188 Q68 168 90 166 L338 145 V231 L68 256Z")
        for (i in 0..5) path(sky, "M${78+i*43} ${182-i*4} l31 -3 v33 l-31 3Z")
        oval(white, 83, 237, 7)
    }

    private fun robot() {
        path(0, "M160 68 V29")
        oval(accent, 160, 28, 12)
        pair {
            path(dark, "M92 228 H145 V293 H77 Q65 277 92 265Z")
            oval(main, 72, 114, 22, 32)
        }
        path(main, "M87 172 H233 L215 250 H105Z")
        path(white, "M65 147 Q54 47 160 48 Q265 47 255 147 Q253 186 160 181 Q69 186 65 147Z")
        oval(ink, 160, 119, 77, 43)
        pair { oval(gold, 126, 120, 11, 22) }
        path(accent, "M160 231 C94 201 151 180 160 204 C170 180 221 204 160 231Z")
        if (alt) page.rotate(99f, 89f, 199f)
        oval(main, 66, 213, 25, 36)
        oval(dark, 58, 252, 25)
        if (alt) page.rotate(-99f, 89f, 199f)
        oval(main, 252, 216, 26, 36)
        oval(dark, 262, 252, 25)
    }
}
