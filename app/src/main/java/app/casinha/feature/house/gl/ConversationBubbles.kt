package app.casinha.feature.house.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import app.casinha.feature.house.HouseSim
import kotlin.math.sin

/** Native emoji atlas uploaded once; at most two small billboards per conversation. */
internal class ConversationBubbles {
    private var program = 0
    private val texture = IntArray(1)
    private var centerUniform = 0; private var scaleUniform = 0
    private var tileUniform = 0; private var opacityUniform = 0; private var atlasUniform = 0
    private val world = FloatArray(4)
    private val clip = FloatArray(4)

    fun create() {
        program = Shaders.program(VERTEX, FRAGMENT)
        centerUniform = GLES30.glGetUniformLocation(program, "uCenter")
        scaleUniform = GLES30.glGetUniformLocation(program, "uScale")
        tileUniform = GLES30.glGetUniformLocation(program, "uTile")
        opacityUniform = GLES30.glGetUniformLocation(program, "uOpacity")
        atlasUniform = GLES30.glGetUniformLocation(program, "uAtlas")
        val size = 96
        val bitmap = Bitmap.createBitmap(size * 4, size * 4, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val tail = Path()
        EMOJIS.forEachIndexed { index, emoji ->
            canvas.save()
            canvas.translate((index % 4 * size).toFloat(), (index / 4 * size).toFloat())
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(244, 247, 254, 255)
            canvas.drawRoundRect(5f, 3f, 91f, 81f, 30f, 30f, paint)
            tail.reset(); tail.moveTo(27f, 75f); tail.lineTo(22f, 92f); tail.lineTo(48f, 77f); tail.close()
            canvas.drawPath(tail, paint)
            paint.color = Color.rgb(125, 210, 225)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f
            canvas.drawRoundRect(5f, 3f, 91f, 81f, 30f, 30f, paint)
            paint.style = Paint.Style.FILL
            paint.color = Color.BLACK; paint.textAlign = Paint.Align.CENTER; paint.textSize = 53f
            canvas.drawText(emoji, 48f, 42f - (paint.ascent() + paint.descent()) / 2f, paint)
            canvas.restore()
        }
        GLES30.glGenTextures(1, texture, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        bitmap.recycle()
    }

    fun draw(residents: List<HouseSim>, vp: FloatArray, projection: FloatArray, reducedMotion: Boolean) {
        if (residents.none { it.bubbleEmoji >= 0 }) return
        GLES30.glUseProgram(program)
        GLES30.glDisableVertexAttribArray(0); GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture[0])
        GLES30.glUniform1i(atlasUniform, 0)
        for (actor in residents) {
            if (actor.bubbleEmoji !in EMOJIS.indices || actor.bubbleAge < 0f) continue
            val age = actor.bubbleAge
            val opacity = (age / 0.18f).coerceIn(0f, 1f) * ((2.4f - age) / 0.4f).coerceIn(0f, 1f)
            world[0] = actor.x + if (reducedMotion) 0f else sin(age * 2.5f) * 0.045f
            world[1] = actor.y + 1.48f + if (reducedMotion) 0f else age * 0.30f
            world[2] = actor.z; world[3] = 1f
            Matrix.multiplyMV(clip, 0, vp, 0, world, 0)
            if (clip[3] <= 0f) continue
            GLES30.glUniform4fv(centerUniform, 1, clip, 0)
            val scale = if (reducedMotion) 0.70f else 0.70f * (0.95f + 0.05f * (age / 0.18f).coerceAtMost(1f))
            GLES30.glUniform2f(scaleUniform, scale * projection[0], scale * projection[5])
            GLES30.glUniform2f(tileUniform, (actor.bubbleEmoji % 4).toFloat(), (actor.bubbleEmoji / 4).toFloat())
            GLES30.glUniform1f(opacityUniform, opacity)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        }
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    fun destroy() {
        GLES30.glDeleteTextures(1, texture, 0)
        GLES30.glDeleteProgram(program)
    }

    companion object {
        private val EMOJIS = arrayOf("🍕", "☕", "🍰", "🎮", "🎵", "🎬", "🌴", "☀️", "🏖️", "🏠", "🪴", "✨", "🥕", "🧼")
        private const val VERTEX = """#version 300 es
uniform vec4 uCenter;
uniform vec2 uScale;
uniform vec2 uTile;
out vec2 vUv;
void main() {
    vec2 corners[6] = vec2[6](vec2(-0.5,-0.5),vec2(0.5,-0.5),vec2(-0.5,0.5),
                              vec2(-0.5,0.5),vec2(0.5,-0.5),vec2(0.5,0.5));
    vec2 corner = corners[gl_VertexID];
    gl_Position = uCenter + vec4(corner * uScale, 0.0, 0.0);
    vUv = (uTile + vec2(corner.x + 0.5, 0.5 - corner.y)) / vec2(4.0, 4.0);
}"""
        private const val FRAGMENT = """#version 300 es
precision mediump float;
uniform sampler2D uAtlas;
uniform float uOpacity;
in vec2 vUv;
out vec4 frag;
void main() { frag = texture(uAtlas, vUv) * uOpacity; }
"""
    }
}
