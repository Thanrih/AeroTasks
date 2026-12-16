package app.casinha.feature.house

import android.opengl.GLES30
import android.opengl.Matrix
import androidx.compose.ui.graphics.Color
import app.casinha.feature.house.gl.GLScene
import app.casinha.feature.house.gl.Mesh
import app.casinha.feature.house.gl.MeshBuilder
import app.casinha.feature.house.gl.Shaders
import app.casinha.feature.house.gl.ConversationBubbles
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Material: cor (com alfa), cor do gradiente de baixo, faixa do gradiente (y local) e luz. */
private class Mat(
    val c: FloatArray, val c2: FloatArray, val g0: Float, val g1: Float,
    val spec: Float, val shin: Float, val rim: Float, val emis: Float, val mode: Int,
    val thickness: Float,
) {
    val transparent get() = c[3] < 0.99f || mode == 2 || mode == 5 || mode == 6
}

private fun rgb(hex: Long) = floatArrayOf(((hex shr 16) and 0xFF) / 255f, ((hex shr 8) and 0xFF) / 255f, (hex and 0xFF) / 255f)

private fun mat(
    hex: Long, alpha: Float = 1f, hex2: Long? = null, g0: Float = 0f, g1: Float = 0f,
    spec: Float = 0.45f, shin: Float = 28f, rim: Float = 0.12f, emis: Float = 0f, mode: Int = 0,
    thickness: Float = 0.6f,
): Mat {
    val c = rgb(hex)
    return Mat(floatArrayOf(c[0], c[1], c[2], alpha), rgb(hex2 ?: hex), g0, g1, spec, shin, rim, emis, mode, thickness)
}

/**
 * Cena 3D da casinha (OpenGL ES 3): cômodo da referência, personagem gelatina e
 * filtro pixel art (a cena é desenhada pequena e ampliada sem suavizar, com pontilhado).
 */
/**
 * [greeter]: só o personagem de [sim], de frente, reagindo a quem usa a tela (login).
 * Usa a câmera do retrato e anima [sim] (que deve ser criado com stayPut).
 */
class HouseRenderer(
    private val sim: HouseSim,
    private val pixelPx: Int,
    private val compact: Boolean,
    portrait: Boolean = false,
    private val greeter: Boolean = false,
) : GLScene {
    private val portrait = portrait || greeter

    // ---- personagem do login: o que a tela pede (thread de UI) ----
    /** Para onde olhar: -1..1 na horizontal (direita da tela = +1) e na vertical (baixo = +1). */
    @Volatile var lookX = 0f
    @Volatile var lookY = 0f
    /** Digitando a senha: tapa os olhos. */
    @Volatile var shy = false
    @Volatile private var waveUntil = 2.4f
    @Volatile private var shakeFrom = -10f
    fun wave() { waveUntil = t + 2.0f }
    /** Não acena ao começar (a abertura escolhe a hora do aceno). */
    fun holdWave() { waveUntil = -1f }
    fun shake() { shakeFrom = t }
    fun cheer() = sim.tapCharacter()
    // estado suavizado (thread de GL)
    private var gYaw = 0f; private var gPitch = 0f; private var shyAmt = 0f; private var waveAmt = 0f
    /** Giro da câmera vindo do arrasto (graus). */
    @Volatile var yawOffset = 0f
    @Volatile var reducedMotion = false
    /** Abertura do app: fundo branco puro e sem o pedestal (a sombra vem da tela). */
    @Volatile var whiteBackdrop = false
    private val bubbles = ConversationBubbles()
    private val mannequin = if (greeter) sim else if (portrait) HouseSim(seed = 0) else null
    private var zoom = 1f
    private var portraitAngle = 0f
    private var portraitResumeAt = 0f
    private var previousFrameNanos = 0L

    /** Camera inputs run on the GL thread, together with simulation and hit testing. */
    fun zoomBy(factor: Float) {
        if (factor.isFinite() && factor > 0f) zoom = (zoom * factor).coerceIn(1f, 4f)
    }

    fun rotateBy(horizontalDp: Float) {
        if (portrait) portraitResumeAt = t + 2f
        yawOffset = if (portrait) (yawOffset + horizontalDp * 0.7f) % 360f
            else (yawOffset - horizontalDp * 0.3f).coerceIn(-40f, 40f)
    }

    private var w = 1; private var h = 1; private var lw = 1; private var lh = 1
    private var sceneProg = 0; private var skyProg = 0; private var pixelProg = 0
    private val fbo = IntArray(1); private val tex = IntArray(1); private val depth = IntArray(1)
    // One immutable low-resolution scene copy shared by every slime, never read from the draw target.
    private val transmissionTex = IntArray(1)

    // uniformes
    private var uVP = 0; private var uM = 0; private var uN = 0; private var uColor = 0; private var uColor2 = 0
    private var uGrad = 0; private var uMat = 0; private var uMode = 0; private var uCam = 0; private var uSun = 0; private var uTime = 0
    private var skyTime = 0; private var pxTex = 0; private var pxLow = 0
    private var uScene = 0; private var uView = 0; private var uScreen = 0; private var uThickness = 0

    private val proj = FloatArray(16); private val view = FloatArray(16); private val vp = FloatArray(16)
    private val invVp = FloatArray(16); private val cam = FloatArray(3)
    private val tmp = FloatArray(16); private val nrm = FloatArray(16)

    private val pool = ArrayList<FloatArray>().apply { repeat(if (portrait) 96 else 700) { add(FloatArray(16)) } }
    private var pi = 0
    private val boxes = HashMap<String, Mesh>()
    private lateinit var sphere: Mesh
    private lateinit var cyl: Mesh
    private lateinit var bell: Mesh
    private lateinit var hatDome: Mesh
    private lateinit var headphoneBand: Mesh
    private lateinit var glassArc: Mesh
    private lateinit var arcBand: Mesh
    private lateinit var pool2: Mesh
    private lateinit var sea: Mesh
    private var startNanos = 0L
    private var t = 0f

    // transparentes adiados (ordenados de trás para frente)
    private val dMesh = arrayOfNulls<Mesh>(160)
    private val dMat = arrayOfNulls<Mat>(160)
    private val dM = arrayOfNulls<FloatArray>(160)
    private val dDist = FloatArray(160)
    private val order = IntArray(160)
    private var dn = 0

    // ---------- materiais ----------
    private val mFloor = mat(0xF8F2E9, hex2 = 0xE4D9CB, mode = 3, spec = 0.35f, shin = 40f)
    private val mWall = mat(0xFFF6EA, spec = 0.1f)
    private val mWallSide = mat(0xF3E6D3, spec = 0.1f)
    private val mMint = mat(0x9FE6D6, spec = 0.6f, shin = 40f, rim = 0.2f)
    private val mMintDeep = mat(0x6FCFBF, spec = 0.6f, shin = 40f, rim = 0.2f)
    private val mSofa = mat(0xAEEBD6, spec = 0.35f, shin = 18f, rim = 0.25f)
    private val mWhite = mat(0xFFFFFF, spec = 0.55f, shin = 36f, rim = 0.15f)
    private val mCream = mat(0xF6EADA, spec = 0.4f, shin = 30f)
    private val mGlass = mat(0xCFF3FF, alpha = 0.26f, spec = 1.4f, shin = 90f, rim = 0.7f)
    private val mGlassMint = mat(0xB8F3E6, alpha = 0.45f, spec = 1.2f, shin = 80f, rim = 0.6f)
    private val mSilver = mat(0xDCE7EE, spec = 1.3f, shin = 70f, rim = 0.4f)
    private val mGlow = mat(0xFFF3C8, spec = 0.8f, shin = 40f, rim = 0.3f, emis = 0.75f)
    private val mPool = mat(0x3CC8F0, hex2 = 0xE6FBFF, mode = 1, spec = 1.0f, shin = 60f)
    private val mSea = mat(0x2AAFE0, hex2 = 0xCFF5FF, mode = 1, spec = 0.8f, shin = 60f)
    private val mWindow = mat(0x9EDCFF, hex2 = 0xE8F8FF, g0 = -1f, g1 = 1f, mode = 4)
    private val mRug = mat(0xC4EFE6, spec = 0.05f, rim = 0.1f)
    private val mLeaf = mat(0x8EE35C, hex2 = 0x2FA64A, g0 = -1f, g1 = 1f, spec = 0.6f, shin = 30f, rim = 0.2f)
    private val mPot = mat(0xD9F6F2, spec = 1f, shin = 60f, rim = 0.35f)
    private val mFruit = mat(0xFFC93C, spec = 0.7f, shin = 30f)
    private val mFlower = mat(0xFF8FB8, spec = 0.5f, shin = 20f, rim = 0.2f)
    private val mShadow = mat(0x1B4A6B, alpha = 0.2f, mode = 2)
    private val mWaterStream = mat(0xB7F3FF, alpha = 0.55f, mode = 4)
    private val mCap = mat(0x168DF2, spec = 0.45f, shin = 48f)
    private val mCapBrim = mat(0x0966C6, spec = 0.45f, shin = 48f)
    private val mHeadphone = mat(0xF5FCFF, spec = 0.7f, shin = 65f)
    private val mCushion = mat(0x246876, spec = 0.35f)
    private val mHeadphoneAccent = mat(0x1BD4DD, spec = 0.8f, shin = 70f)
    private val mBeanie = mat(0xA270F2, spec = 0.2f, shin = 18f)
    private val mBeanieBand = mat(0x704AD4, spec = 0.2f, shin = 18f)
    private val mGold = mat(0xFFC94F, spec = 0.8f, shin = 65f)
    private val mEye = mat(0x103040, spec = 1.2f, shin = 80f)
    // Deferred along with the gel, so floating faces never enter the refraction snapshot.
    private val mShine = mat(0xFFFFFF, mode = 6)
    private val mBlush = mat(0xFF9DB3, alpha = 0.7f, mode = 6)
    private val mMouth = mat(0xB8324F, mode = 6)
    private val mTongue = mat(0xFF7A90, mode = 6)
    private var lastColor: Color? = null
    private lateinit var mBody: Mat
    private lateinit var mHead: Mat
    private lateinit var mArm: Mat

    // ---------- ciclo de vida ----------

    override fun onCreate() {
        if (!portrait) bubbles.create()
        sceneProg = Shaders.program(Shaders.SCENE_VS, Shaders.SCENE_FS)
        skyProg = Shaders.program(Shaders.FULL_VS, Shaders.SKY_FS)
        pixelProg = Shaders.program(Shaders.FULL_VS, Shaders.PIXEL_FS)
        fun u(p: Int, n: String) = GLES30.glGetUniformLocation(p, n)
        uVP = u(sceneProg, "uVP"); uM = u(sceneProg, "uM"); uN = u(sceneProg, "uN")
        uColor = u(sceneProg, "uColor"); uColor2 = u(sceneProg, "uColor2"); uGrad = u(sceneProg, "uGrad")
        uMat = u(sceneProg, "uMat"); uMode = u(sceneProg, "uMode"); uCam = u(sceneProg, "uCam")
        uSun = u(sceneProg, "uSun"); uTime = u(sceneProg, "uTime")
        skyTime = u(skyProg, "uTime"); pxTex = u(pixelProg, "uTex"); pxLow = u(pixelProg, "uLow")
        uScene = u(sceneProg, "uScene"); uView = u(sceneProg, "uView")
        uScreen = u(sceneProg, "uScreen"); uThickness = u(sceneProg, "uThickness")

        sphere = MeshBuilder.sphere()
        cyl = MeshBuilder.roundedCylinder(0.18f)
        hatDome = MeshBuilder.lathe((0..8).map { i ->
            val angle = i * PI / 16
            cos(angle).toFloat() to sin(angle).toFloat()
        }, 24)
        headphoneBand = MeshBuilder.lathe(listOf(1f to -0.09f, 1f to 0.09f),
            segments = 20, arcStart = 0f, arc = PI.toFloat())
        // corpo de sino da gelatina (altura ~0.53)
        bell = MeshBuilder.lathe(
            listOf(0f to 0f, 0.22f to 0f, 0.31f to 0.02f, 0.345f to 0.08f, 0.33f to 0.2f, 0.27f to 0.34f,
                0.2f to 0.45f, 0.12f to 0.52f, 0f to 0.54f),
            28,
        )
        if (!portrait) {
            glassArc = MeshBuilder.arcStrip(3f, 2.9f, (PI / 2).toFloat(), PI.toFloat(), 28)
            arcBand = MeshBuilder.arcStrip(3.0f, 0.12f, (PI / 2).toFloat(), PI.toFloat(), 28)
            pool2 = MeshBuilder.sector(2.95f, (PI / 2).toFloat(), PI.toFloat(), 28)
            sea = MeshBuilder.quad(80f)
        }
        GLES30.glGenFramebuffers(1, fbo, 0)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glGenTextures(1, transmissionTex, 0)
        GLES30.glGenRenderbuffers(1, depth, 0)
    }

    override fun onResize(width: Int, height: Int) {
        w = max(1, width); h = max(1, height)
        lw = max(1, (w + pixelPx - 1) / pixelPx); lh = max(1, (h + pixelPx - 1) / pixelPx)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, lw, lh, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, depth[0])
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, lw, lh)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex[0], 0)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, depth[0])
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, transmissionTex[0])
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, lw, lh, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    override fun onDestroy() {
        if (!portrait) bubbles.destroy()
        boxes.values.forEach { it.release() }
        boxes.clear()
        listOf(sphere, cyl, bell, hatDome, headphoneBand).forEach { it.release() }
        if (!portrait) listOf(glassArc, arcBand, pool2, sea).forEach { it.release() }
        GLES30.glDeleteFramebuffers(1, fbo, 0)
        GLES30.glDeleteTextures(1, tex, 0)
        GLES30.glDeleteTextures(1, transmissionTex, 0)
        GLES30.glDeleteRenderbuffers(1, depth, 0)
        GLES30.glDeleteProgram(sceneProg); GLES30.glDeleteProgram(skyProg); GLES30.glDeleteProgram(pixelProg)
    }

    // ---------- câmera e toque ----------

    private fun setupCamera() {
        val aspect = w.toFloat() / h
        if (portrait) {
            val actor = requireNotNull(mannequin)
            val distance = max(3.6f, 0.52f / (0.268f * aspect))
            cam[0] = actor.x; cam[1] = 0.90f; cam[2] = actor.z + distance
            Matrix.perspectiveM(proj, 0, 30f, aspect, 0.1f, 30f)
            Matrix.setLookAtM(view, 0, cam[0], cam[1], cam[2], actor.x, 0.60f, actor.z, 0f, 1f, 0f)
            Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
            Matrix.invertM(invVp, 0, vp, 0)
            return
        }
        val fovY = 30f
        val tanY = tan(Math.toRadians(fovY / 2.0)).toFloat()
        val halfW = if (compact) 5.9f else 5.4f
        val halfH = if (compact) 3.3f else 3.4f
        val dist = max(halfW / (tanY * aspect), halfH / tanY) / zoom
        val yaw = Math.toRadians((-20f + yawOffset).toDouble())
        val pitch = Math.toRadians(if (compact) 32.0 else 36.0)
        // Progressively frame the character as we zoom in; at 1x show the whole room.
        val follow = ((zoom - 1f) / 1.5f).coerceIn(0f, 1f)
        val tx = 4.2f + (sim.x - 4.2f) * follow
        val roomY = if (compact) 0.95f else 0.8f
        val ty = roomY + (sim.y + 0.6f - roomY) * follow
        val tz = 3.1f + (sim.z - 3.1f) * follow
        cam[0] = tx + (dist * cos(pitch) * sin(yaw)).toFloat()
        cam[1] = ty + (dist * sin(pitch)).toFloat()
        cam[2] = tz + (dist * cos(pitch) * cos(yaw)).toFloat()
        Matrix.perspectiveM(proj, 0, fovY, aspect, 0.5f, 220f)
        Matrix.setLookAtM(view, 0, cam[0], cam[1], cam[2], tx, ty, tz, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
        Matrix.invertM(invVp, 0, vp, 0)
    }

    /** Toque em px da view: personagem → pulinho; sofá → senta; chão → anda até lá. */
    fun tap(px: Float, py: Float) {
        val nx = 2f * px / w - 1f
        val ny = 1f - 2f * py / h
        val a = floatArrayOf(nx, ny, -1f, 1f); val b = floatArrayOf(nx, ny, 1f, 1f)
        val o = FloatArray(4); val f = FloatArray(4)
        Matrix.multiplyMV(o, 0, invVp, 0, a, 0); Matrix.multiplyMV(f, 0, invVp, 0, b, 0)
        for (i in 0..2) { o[i] /= o[3]; f[i] /= f[3] }
        val d = floatArrayOf(f[0] - o[0], f[1] - o[1], f[2] - o[2])
        val len = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]); for (i in 0..2) d[i] /= len

        // personagem (esfera)
        var touched: HouseSim? = null
        var tChar = Float.MAX_VALUE
        for (actor in sim.residents) {
            val cx = actor.x - o[0]; val cy = actor.y + actor.hop + 0.6f - o[1]; val cz = actor.z - o[2]
            val along = cx * d[0] + cy * d[1] + cz * d[2]
            val perp2 = cx * cx + cy * cy + cz * cz - along * along
            if (along > 0f && perp2 < 0.6f * 0.6f && along < tChar) {
                touched = actor
                tChar = along
            }
        }
        // Furniture targets use the same positions as the meshes and navigation.
        val s = sim.sofa
        var objectId = "sofa"
        var nearest = rayBox(o, d, s.x0 - 0.1f, 0f, s.z0 - 0.1f, s.x1, 1.1f, s.z1 + 0.1f)
        for (fixture in HouseFixtures.all) {
            val low = if (fixture.id == "sink") 0.8f else 0f
            val high = when (fixture.id) { "fridge" -> 1.9f; "sink" -> 1.3f; else -> 1.05f }
            val distance = rayBox(o, d, fixture.x0, low, fixture.z0, fixture.x1, high, fixture.z1)
            if (distance < nearest) { nearest = distance; objectId = fixture.id }
        }
        if (touched != null && tChar <= nearest) { touched.tapCharacter(); return }
        if (nearest < Float.MAX_VALUE) {
            if (objectId == "sofa") sim.tapSofa() else sim.tapFixture(objectId)
            return
        }
        if (d[1] < -1e-4f) {
            val tf = -o[1] / d[1]
            val fx = o[0] + d[0] * tf; val fz = o[2] + d[2] * tf
            if (fx in 0f..8f && fz in 0f..6f) sim.tapFloor(fx, fz)
        }
    }

    private fun rayBox(o: FloatArray, d: FloatArray, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float): Float {
        var tmin = -Float.MAX_VALUE; var tmax = Float.MAX_VALUE
        val mn = floatArrayOf(x0, y0, z0); val mx = floatArrayOf(x1, y1, z1)
        for (i in 0..2) {
            if (kotlin.math.abs(d[i]) < 1e-6f) { if (o[i] < mn[i] || o[i] > mx[i]) return Float.MAX_VALUE; continue }
            var a = (mn[i] - o[i]) / d[i]; var b = (mx[i] - o[i]) / d[i]
            if (a > b) { val q = a; a = b; b = q }
            tmin = max(tmin, a); tmax = minOf(tmax, b)
        }
        return if (tmax >= tmin && tmax > 0f) max(tmin, 0f) else Float.MAX_VALUE
    }

    // ---------- quadro ----------

    override fun onDraw(nanos: Long) {
        if (startNanos == 0L) startNanos = nanos
        t = (nanos - startNanos) / 1e9f
        if (greeter) {
            val dt = if (previousFrameNanos == 0L) 0f else ((nanos - previousFrameNanos) / 1e9f).coerceAtMost(0.05f)
            sim.tick(nanos)
            val k = (dt * 7f).coerceAtMost(1f)
            gYaw += (lookX * 38f - gYaw) * k
            gPitch += (lookY * 14f - gPitch) * k
            shyAmt += ((if (shy) 1f else 0f) - shyAmt) * (dt * 9f).coerceAtMost(1f)
            waveAmt += ((if (t < waveUntil && !shy) 1f else 0f) - waveAmt) * (dt * 6f).coerceAtMost(1f)
        }
        if (portrait && !greeter && !reducedMotion && previousFrameNanos != 0L && t >= portraitResumeAt) {
            portraitAngle = (portraitAngle + ((nanos - previousFrameNanos) / 1e9f).coerceAtMost(0.05f) * 18f) % 360f
        }
        previousFrameNanos = nanos
        if (!portrait) sim.tick(nanos)
        setupCamera()
        pi = 0; dn = 0
        updateJellyColors()

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glViewport(0, 0, lw, lh)
        if (whiteBackdrop) GLES30.glClearColor(1f, 1f, 1f, 1f)
        else if (portrait) GLES30.glClearColor(44f / 48f, 46f / 48f, 1f, 1f)
        else GLES30.glClearColor(0.8f, 0.93f, 1f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // céu
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisableVertexAttribArray(0); GLES30.glDisableVertexAttribArray(1)
        GLES30.glUseProgram(skyProg)
        GLES30.glUniform1f(skyTime, t)
        if (!portrait) GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)

        // cena
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glUseProgram(sceneProg)
        GLES30.glUniformMatrix4fv(uVP, 1, false, vp, 0)
        GLES30.glUniform3f(uCam, cam[0], cam[1], cam[2])
        GLES30.glUniform3f(uSun, -0.45f, 0.85f, 0.55f)
        GLES30.glUniform1f(uTime, t)
        GLES30.glUniformMatrix4fv(uView, 1, false, view, 0)
        GLES30.glUniform4f(uScreen, lw.toFloat(), lh.toFloat(), proj[0], proj[5])
        GLES30.glUniform1i(uScene, 1)
        if (portrait) buildPortrait() else synchronized(sim) { buildScene() }
        if (portrait || sim.residents.isNotEmpty()) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, transmissionTex[0])
            GLES30.glCopyTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, 0, 0, lw, lh)
        }
        drawTransparent()
        if (!portrait) bubbles.draw(sim.residents, vp, proj, reducedMotion)

        // filtro pixel art na tela
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, w, h)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisableVertexAttribArray(0); GLES30.glDisableVertexAttribArray(1)
        GLES30.glUseProgram(pixelProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glUniform1i(pxTex, 0)
        GLES30.glUniform2f(pxLow, lw.toFloat(), lh.toFloat())
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    private val characterMaterials = HashMap<Color, Array<Mat>>()

    private fun updateJellyColors(c: Color = sim.color) {
        if (c == lastColor) return
        lastColor = c
        val materials = characterMaterials.getOrPut(c) { jellyMaterials(c) }
        mBody = materials[0]; mHead = materials[1]; mArm = materials[2]; eyeMat = materials[3]
    }

    private fun jellyMaterials(c: Color): Array<Mat> {
        val p = JellyPalette.from(c)
        fun hx(col: Color) = (((col.red * 255).toInt() shl 16) or ((col.green * 255).toInt() shl 8) or (col.blue * 255).toInt()).toLong()
        return arrayOf(
            mat(hx(p.base), alpha = 0.5f, hex2 = hx(p.glow), g0 = 0.02f, g1 = 0.42f,
                spec = 0.8f, shin = 85f, mode = 5, thickness = 0.65f),
            mat(hx(p.base), alpha = 0.4f, hex2 = hx(p.light), g0 = -0.9f, g1 = 0.9f,
                spec = 0.9f, shin = 100f, mode = 5, thickness = 0.68f),
            mat(hx(p.base), alpha = 0.35f, hex2 = hx(p.glow), g0 = -0.2f, g1 = 0.2f,
                spec = 0.65f, shin = 70f, mode = 5, thickness = 0.15f),
            mat(hx(p.eye), mode = 6),
        )
    }
    private var eyeMat: Mat = mEye

    // ---------- helpers de matriz ----------

    private fun nm(): FloatArray {
        if (pi == pool.size) pool.add(FloatArray(16))
        return pool[pi++]
    }

    private fun trs(
        parent: FloatArray?, tx: Float = 0f, ty: Float = 0f, tz: Float = 0f,
        ry: Float = 0f, rx: Float = 0f, rz: Float = 0f,
        sx: Float = 1f, sy: Float = 1f, sz: Float = 1f,
    ): FloatArray {
        val r = nm()
        if (parent == null) Matrix.setIdentityM(r, 0) else System.arraycopy(parent, 0, r, 0, 16)
        Matrix.translateM(r, 0, tx, ty, tz)
        if (ry != 0f) Matrix.rotateM(r, 0, ry, 0f, 1f, 0f)
        if (rx != 0f) Matrix.rotateM(r, 0, rx, 1f, 0f, 0f)
        if (rz != 0f) Matrix.rotateM(r, 0, rz, 0f, 0f, 1f)
        if (sx != 1f || sy != 1f || sz != 1f) Matrix.scaleM(r, 0, sx, sy, sz)
        return r
    }

    /** Entrada elástica: cada grupo de móveis "brota" do chão com quique, um após o outro. */
    private fun pop(index: Int, px: Float, pz: Float): FloatArray {
        val k = t - 0.15f - index * 0.08f
        val s = when {
            k <= 0f -> 0.001f
            k > 2.5f -> 1f
            else -> 1f - exp(-6.5f * k) * cos(13f * k)
        }
        val r = trs(null, px, 0f, pz, sx = s, sy = s, sz = s)
        Matrix.translateM(r, 0, -px, 0f, -pz)
        return r
    }

    private fun box(hx: Float, hy: Float, hz: Float, r: Float): Mesh =
        boxes.getOrPut("$hx|$hy|$hz|$r") { MeshBuilder.roundedBox(hx, hy, hz, r) }

    private fun draw(mesh: Mesh, m: FloatArray, mat: Mat) {
        if (mat.transparent) {
            if (dn >= dMesh.size) return
            dMesh[dn] = mesh; dMat[dn] = mat; dM[dn] = m
            val dx = m[12] - cam[0]; val dy = m[13] - cam[1]; val dz = m[14] - cam[2]
            dDist[dn] = dx * dx + dy * dy + dz * dz
            dn++
            return
        }
        drawNow(mesh, m, mat)
    }

    private fun drawNow(mesh: Mesh, m: FloatArray, mat: Mat) {
        Matrix.invertM(tmp, 0, m, 0)
        Matrix.transposeM(nrm, 0, tmp, 0)
        GLES30.glUniformMatrix4fv(uM, 1, false, m, 0)
        GLES30.glUniformMatrix4fv(uN, 1, false, nrm, 0)
        GLES30.glUniform4fv(uColor, 1, mat.c, 0)
        GLES30.glUniform3fv(uColor2, 1, mat.c2, 0)
        GLES30.glUniform2f(uGrad, mat.g0, mat.g1)
        GLES30.glUniform4f(uMat, mat.spec, mat.shin, mat.rim, mat.emis)
        GLES30.glUniform1i(uMode, mat.mode)
        if (mat.mode == 5 || mat.mode == 6) {
            GLES30.glEnable(GLES30.GL_CULL_FACE)
            GLES30.glCullFace(GLES30.GL_BACK)
            if (mat.mode == 5) GLES30.glUniform1f(uThickness, mat.thickness)
        } else GLES30.glDisable(GLES30.GL_CULL_FACE)
        mesh.draw()
    }

    private fun drawTransparent() {
        for (i in 0 until dn) order[i] = i
        // ordena de longe para perto (inserção: poucos itens)
        for (i in 1 until dn) {
            val v = order[i]; var j = i - 1
            while (j >= 0 && dDist[order[j]] < dDist[v]) { order[j + 1] = order[j]; j-- }
            order[j + 1] = v
        }
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        for (i in 0 until dn) { val k = order[i]; drawNow(dMesh[k]!!, dM[k]!!, dMat[k]!!) }
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
    }

    // ---------- a cena ----------

    private fun buildScene() {
        // mar e base
        draw(sea, trs(null, 4f, -0.42f, 3f), mSea)
        draw(box(4.15f, 0.22f, 3.15f, 0.12f), trs(null, 4f, -0.22f, 3f), mFloor)
        draw(pool2, trs(null, 8f, 0.015f, 0f), mPool)

        // paredes (fundo e esquerda) + janela
        draw(box(2.65f, 1.5f, 0.1f, 0.05f), trs(null, 2.55f, 1.5f, -0.1f), mWall)
        draw(box(0.1f, 1.5f, 3.1f, 0.05f), trs(null, -0.1f, 1.5f, 3f), mWallSide)
        draw(box(0.66f, 0.6f, 0.02f, 0.02f), trs(null, 4.0f, 2.15f, 0.01f), mWhite)
        draw(box(0.58f, 0.52f, 0.02f, 0.02f), trs(null, 4.0f, 2.15f, 0.03f), mWindow)
        draw(box(0.02f, 0.62f, 0.66f, 0.02f), trs(null, 0.01f, 2.05f, 3.4f), mWhite)
        draw(box(0.02f, 0.54f, 0.58f, 0.02f), trs(null, 0.03f, 2.05f, 3.4f), mWindow)

        // vidro curvo com caixilhos, piscina do lado de fora
        draw(arcBand, trs(null, 8f, 0f, 0f), mWhite)
        draw(arcBand, trs(null, 8f, 2.88f, 0f), mWhite)
        for (k in 0..6) {
            val a = PI / 2 + PI / 2 * k / 6
            draw(cyl, trs(null, (8 + 3 * cos(a)).toFloat(), 0f, (3 * sin(a)).toFloat(), sx = 0.045f, sy = 3f, sz = 0.045f), mWhite)
        }
        draw(glassArc, trs(null, 8f, 0f, 0f), mGlass)
        draw(box(0.03f, 1.45f, 1.5f, 0.02f), trs(null, 8f, 1.45f, 4.5f), mGlass)
        for (zz in floatArrayOf(4.5f, 6f)) draw(cyl, trs(null, 8f, 0f, zz, sx = 0.045f, sy = 3f, sz = 0.045f), mWhite)
        // espreguiçadeira na borda da piscina
        draw(box(0.25f, 0.06f, 0.55f, 0.05f), trs(null, 7.1f, 0.25f, 0.9f, ry = 35f), mWhite)
        draw(box(0.25f, 0.05f, 0.25f, 0.05f), trs(null, 7.3f, 0.45f, 1.25f, ry = 35f, rx = -40f), mWhite)

        rug(); kitchen(); dining(); stairs(); sofa(); coffeeTable(); lamps(); plants()
        for (actor in sim.residents) {
            updateJellyColors(actor.color)
            character(actor)
        }
    }

    private fun rug() {
        draw(cyl, trs(null, 5.3f, 0.005f, 4.5f, sx = 1.55f, sy = 0.02f, sz = 1.2f), mRug)
    }

    private fun kitchen() {
        val g = pop(0, 1.5f, 0.4f)
        draw(box(1.5f, 0.44f, 0.32f, 0.08f), trs(g, 1.6f, 0.44f, 0.34f), mMint)
        draw(box(1.55f, 0.04f, 0.36f, 0.03f), trs(g, 1.6f, 0.91f, 0.36f), mWhite)
        // armários altos de vidro
        draw(box(1.2f, 0.36f, 0.18f, 0.06f), trs(g, 1.75f, 1.95f, 0.2f), mGlassMint)
        draw(box(1.2f, 0.02f, 0.2f, 0.02f), trs(g, 1.75f, 1.58f, 0.2f), mWhite)
        // fogão, pia e frutas
        draw(box(0.3f, 0.01f, 0.22f, 0.01f), trs(g, 0.8f, 0.955f, 0.36f), mSilver)
        draw(cyl, trs(g, 2.3f, 0.93f, 0.36f, sx = 0.27f, sy = 0.03f, sz = 0.21f), mSilver)
        draw(cyl, trs(g, 2.3f, 0.963f, 0.36f, sx = 0.21f, sy = 0.005f, sz = 0.16f), mPool)
        draw(cyl, trs(g, 2.3f, 0.95f, 0.18f, sx = 0.025f, sy = 0.3f, sz = 0.025f), mSilver)
        draw(cyl, trs(g, 2.3f, 1.23f, 0.18f, rx = 90f, sx = 0.025f, sy = 0.19f, sz = 0.025f), mSilver)
        if (sim.washingDishes) {
            draw(cyl, trs(g, 2.3f, 0.98f, 0.36f, sx = 0.014f, sy = 0.25f, sz = 0.014f), mWaterStream)
            draw(sphere, trs(g, 2.3f + sin(t * 5f) * 0.045f, 1.0f, 0.47f,
                rx = 65f + sin(t * 5f) * 12f, sx = 0.16f, sy = 0.02f, sz = 0.16f), mWhite)
            for (i in 0..3) {
                val phase = (t * 0.7f + i * 0.25f) % 1f
                draw(sphere, trs(g, 2.3f + sin(i * 2.1f + t) * 0.17f, 1.0f + phase * 0.25f,
                    0.40f + cos(i * 1.7f) * 0.12f, sx = 0.025f, sy = 0.025f, sz = 0.025f), mWaterStream)
            }
        }
        for (i in 0..2) draw(sphere, trs(g, 1.5f + i * 0.09f, 1.0f, 0.4f + (i % 2) * 0.06f, sx = 0.06f, sy = 0.06f, sz = 0.06f), mFruit)
        // geladeira retrô
        val f = pop(1, 0.42f, 1.4f)
        draw(box(0.06f, 0.92f, 0.38f, 0.06f), trs(f, 0.08f, 0.92f, 1.4f), mMint)
        for (zz in floatArrayOf(1.06f, 1.74f))
            draw(box(0.35f, 0.92f, 0.045f, 0.04f), trs(f, 0.45f, 0.92f, zz), mMint)
        for (yy in floatArrayOf(0.07f, 1.77f))
            draw(box(0.35f, 0.06f, 0.35f, 0.04f), trs(f, 0.45f, yy, 1.4f), mMint)
        draw(box(0.02f, 0.79f, 0.29f, 0.02f), trs(f, 0.16f, 0.92f, 1.4f), mWhite)
        for (yy in floatArrayOf(0.54f, 1.1f))
            draw(box(0.30f, 0.022f, 0.29f, 0.01f), trs(f, 0.46f, yy, 1.4f), mWhite)
        draw(sphere, trs(f, 0.58f, 0.63f, 1.30f, sx = 0.07f, sy = 0.07f, sz = 0.07f), mFruit)
        draw(cyl, trs(f, 0.57f, 1.13f, 1.48f, sx = 0.07f, sy = 0.20f, sz = 0.07f), mPot)
        val door = trs(f, 0.83f, 0f, 1.78f, ry = -sim.fridgeDoor.x.coerceIn(0f, 1f) * 92f)
        draw(box(0.055f, 0.90f, 0.37f, 0.07f), trs(door, 0f, 0.92f, -0.38f), mMint)
        draw(box(0.06f, 0.015f, 0.36f, 0.01f), trs(door, 0f, 1.2f, -0.38f), mMintDeep)
        draw(box(0.025f, 0.22f, 0.025f, 0.02f), trs(door, 0.09f, 1.45f, -0.63f), mSilver)
        draw(box(0.025f, 0.12f, 0.025f, 0.02f), trs(door, 0.09f, 1.0f, -0.63f), mSilver)
    }

    private fun dining() {
        val cx = 2.0f; val cz = 3.0f
        val g = pop(3, cx, cz)
        draw(cyl, trs(g, cx, 0f, cz, sx = 0.38f, sy = 0.03f, sz = 0.38f), mGlassMint)
        draw(cyl, trs(g, cx, 0f, cz, sx = 0.07f, sy = 0.72f, sz = 0.07f), mGlassMint)
        draw(cyl, trs(g, cx, 0.72f, cz, sx = 0.6f, sy = 0.05f, sz = 0.6f), mGlass)
        draw(sphere, trs(g, cx, 0.82f, cz, sx = 0.14f, sy = 0.08f, sz = 0.14f), mPot)
        draw(sphere, trs(g, cx, 0.9f, cz, sx = 0.07f, sy = 0.07f, sz = 0.07f), mFruit)
        draw(cyl, trs(null, cx, 0.012f, cz, sx = 0.9f, sy = 0.001f, sz = 0.9f), mShadow)
        for (chair in HouseFixtures.chairs) {
            val px = chair.spotX; val pz = chair.spotZ
            val ry = Math.toDegrees(chair.spotYaw.toDouble()).toFloat() - 180f
            val c = trs(g, px, 0f, pz, ry = ry)
            draw(cyl, trs(c, 0f, 0f, 0f, sx = 0.05f, sy = 0.45f, sz = 0.05f), mSilver)
            draw(box(0.22f, 0.06f, 0.22f, 0.06f), trs(c, 0f, 0.48f, 0f), mWhite)
            draw(box(0.22f, 0.24f, 0.05f, 0.05f), trs(c, 0f, 0.78f, 0.2f, rx = -8f), mWhite)
        }
    }

    private fun stairs() {
        val g = pop(2, 4f, 1f)
        val steps = 8
        for (i in 0 until steps) {
            val top = (i + 1) * 0.3f
            val zc = 2.0f - i * 0.25f - 0.125f
            draw(box(0.6f, top / 2, 0.125f, 0.035f), trs(g, 4.0f, top / 2, zc), mCream)
            // painel de vidro do guarda-corpo
            draw(box(0.02f, 0.32f, 0.125f, 0.015f), trs(g, 4.62f, top + 0.32f, zc), mGlass)
        }
        draw(cyl, trs(g, 4.64f, 0.6f, 2.0f, rx = -39.8f, sx = 0.035f, sy = 3.12f, sz = 0.035f), mSilver)
    }

    private fun sofa() {
        val s = sim.sofa
        val b = sim.sofaBoing.x
        val sy = (1f + b * 0.06f).coerceIn(0.85f, 1.15f)
        val sxz = 1f / sqrt(sy)
        val cx = (s.x0 + s.x1) / 2; val cz = (s.z0 + s.z1) / 2
        val p = pop(4, cx, cz)
        val g = trs(p, cx, 0f, cz, sx = sxz, sy = sy, sz = sxz)
        draw(cyl, trs(null, cx, 0.012f, cz, sx = 0.8f, sy = 0.001f, sz = 1.5f), mShadow)
        draw(box(0.48f, 0.2f, 1.15f, 0.1f), trs(g, 0f, 0.2f, 0f), mSofa)
        draw(box(0.4f, 0.09f, 0.5f, 0.09f), trs(g, -0.05f, 0.47f, -0.53f), mSofa)
        draw(box(0.4f, 0.09f, 0.5f, 0.09f), trs(g, -0.05f, 0.47f, 0.53f), mSofa)
        draw(box(0.14f, 0.42f, 1.15f, 0.12f), trs(g, 0.36f, 0.55f, 0f), mSofa)
        draw(box(0.48f, 0.33f, 0.13f, 0.12f), trs(g, 0f, 0.33f, -1.1f), mSofa)
        draw(box(0.48f, 0.33f, 0.13f, 0.12f), trs(g, 0f, 0.33f, 1.1f), mSofa)
        draw(box(0.07f, 0.2f, 0.22f, 0.07f), trs(g, 0.18f, 0.72f, -0.62f, rz = 12f), mWhite)
        draw(box(0.07f, 0.2f, 0.22f, 0.07f), trs(g, 0.18f, 0.72f, 0.6f, rz = 12f, ry = 8f), mWhite)
    }

    private fun coffeeTable() {
        val cx = 5.5f; val cz = 4.5f
        val g = pop(5, cx, cz)
        draw(cyl, trs(null, cx, 0.012f, cz, sx = 0.65f, sy = 0.001f, sz = 0.65f), mShadow)
        draw(cyl, trs(g, cx, 0f, cz, sx = 0.32f, sy = 0.38f, sz = 0.32f), mGlassMint)
        draw(cyl, trs(g, cx, 0.38f, cz, sx = 0.52f, sy = 0.05f, sz = 0.52f), mGlass)
        draw(sphere, trs(g, cx + 0.05f, 0.53f, cz, sx = 0.1f, sy = 0.12f, sz = 0.1f), mPot)
        for (k in 0 until 5) {
            val a = k * 72.0 * PI / 180
            draw(sphere, trs(g, cx + 0.05f + (0.08 * cos(a)).toFloat(), 0.72f, cz + (0.08 * sin(a)).toFloat(), sx = 0.07f, sy = 0.07f, sz = 0.07f), mFlower)
        }
        draw(sphere, trs(g, cx + 0.05f, 0.74f, cz, sx = 0.04f, sy = 0.04f, sz = 0.04f), mFruit)
        draw(box(0.14f, 0.03f, 0.1f, 0.02f), trs(g, cx - 0.22f, 0.45f, cz + 0.15f, ry = 20f), mWhite)
    }

    private fun lamps() {
        val g = pop(6, 6.5f, 4f)
        val bob = sin(t * 1.4f) * 0.02f
        // globos pendentes sobre a mesa
        for ((lx, lz) in listOf(1.75f to 2.9f, 2.25f to 3.1f)) {
            draw(cyl, trs(g, lx, 2.35f, lz, sx = 0.008f, sy = 0.65f, sz = 0.008f), mSilver)
            draw(sphere, trs(g, lx, 2.3f + bob, lz, sx = 0.17f, sy = 0.17f, sz = 0.17f), mGlow)
        }
        // mesinha lateral com globo
        draw(cyl, trs(g, 7.4f, 0f, 3.0f, sx = 0.24f, sy = 0.5f, sz = 0.24f), mGlassMint)
        draw(sphere, trs(g, 7.4f, 0.72f + bob, 3.0f, sx = 0.2f, sy = 0.2f, sz = 0.2f), mGlow)
        // luminária de arco prateada
        draw(cyl, trs(g, 6.5f, 0f, 5.6f, sx = 0.2f, sy = 0.04f, sz = 0.2f), mSilver)
        draw(cyl, trs(g, 6.5f, 0f, 5.6f, sx = 0.03f, sy = 2.1f, sz = 0.03f), mSilver)
        draw(cyl, trs(g, 6.5f, 2.08f, 5.6f, ry = -130f, rx = 100f, sx = 0.03f, sy = 0.72f, sz = 0.03f), mSilver)
        draw(sphere, trs(g, 6.0f, 1.95f, 5.15f, sx = 0.3f, sy = 0.16f, sz = 0.3f), mSilver)
        draw(sphere, trs(g, 6.0f, 1.85f, 5.15f, sx = 0.12f, sy = 0.08f, sz = 0.12f), mGlow)
    }

    private fun plants() {
        val scales = floatArrayOf(1.35f, 1.0f, 0.95f)
        for (k in sim.plants.indices) {
            val px = sim.plants[k][0]; val pz = sim.plants[k][1]; val s = scales[k]
            val g = pop(7 + k, px, pz)
            draw(cyl, trs(null, px, 0.012f, pz, sx = 0.4f * s, sy = 0.001f, sz = 0.4f * s), mShadow)
            draw(cyl, trs(g, px, 0f, pz, sx = 0.22f * s, sy = 0.4f * s, sz = 0.22f * s), mPot)
            val sway = sim.plantBoing[k].x * 9f + sin(t * 1.3f + k) * 2f
            val top = trs(g, px, 0.38f * s, pz, rz = sway, rx = sway * 0.4f)
            for (i in 0 until 9) {
                val ry = i * 40f + k * 13f
                val tilt = 25f + (i % 3) * 14f
                val leaf = trs(top, 0f, 0f, 0f, ry = ry, rx = tilt)
                val ls = s * (0.85f + (i % 2) * 0.2f)
                draw(sphere, trs(leaf, 0f, 0.3f * ls, 0f, sx = 0.11f * ls, sy = 0.32f * ls, sz = 0.035f * ls), mLeaf)
            }
        }
    }

    private fun character(sim: HouseSim) {
        val U = 1.1f
        val sq = sim.squash.x.coerceIn(0.55f, 1.6f)
        val sxz = 1f / sqrt(sq)
        val shakeAge = t - shakeFrom
        val shakeDeg = if (greeter && shakeAge in 0f..0.7f && !reducedMotion) sin(shakeAge * 28f) * 18f * (1f - shakeAge / 0.7f) else 0f
        val yawDeg = if (greeter) gYaw + shakeDeg else if (portrait) yawOffset + portraitAngle
            else Math.toDegrees(sim.yaw.toDouble()).toFloat()
        val baseY = sim.y + sim.hop
        val p = if (portrait) null else pop(9, sim.x, sim.z)

        val chatting = sim.socialBusy && !reducedMotion && sim.readyToChat
        val nod = if (chatting) sin(sim.time * if (sim.speaking) 8f else 3f) * if (sim.speaking) 4f else 1.8f else 0f
        val washing = sim.activity == HouseActivity.WashDishes
        val looking = sim.activity == HouseActivity.LookFridge
        val workingLean = if (washing) 10f else if (looking) 8f else 0f
        val greetPitch = if (greeter) gPitch + shyAmt * 6f else 0f
        val root = trs(p, sim.x, baseY, sim.z, ry = yawDeg, rx = Math.toDegrees(sim.lean.x.toDouble()).toFloat() + nod + workingLean + greetPitch)
        val body = trs(root, sx = U * sxz, sy = U * sq, sz = U * sxz)
        draw(bell, body, mBody)

        // braços de gota
        for (side in intArrayOf(-1, 1)) {
            val talkWave = if (chatting && sim.speaking) sin(sim.time * 6f + side) * 16f else 0f
            val scrub = if (washing && !reducedMotion) sin(sim.time * 7f + side * 0.5f) * 14f else 0f
            val sw = if (washing) -65f + scrub else sim.armSwing * 25f * side + talkWave
            var ax = side * if (washing) 0.14f else 0.3f
            var ay = if (washing) 0.95f else 0.33f
            var az = if (washing) 0.35f else 0.02f
            var arx = sw
            var arz = side * (if (washing) 8f else 30f + if (sim.happy) 50f else 0f)
            if (greeter) {
                // aceno: o braço da esquerda da tela sobe e balança
                if (side == -1 && waveAmt > 0.01f) {
                    val wag = if (reducedMotion) 0f else sin(t * 11f) * 22f
                    arz = arz + (side * (135f + wag) - arz) * waveAmt
                    arx *= 1f - waveAmt
                }
                // vergonha: as duas mãos na frente dos olhos
                if (shyAmt > 0.01f) {
                    val s = shyAmt
                    ax += (side * 0.16f - ax) * s; ay += (0.6f - ay) * s; az += (0.3f - az) * s
                    arx += (-165f - arx) * s; arz += (-side * 20f - arz) * s
                }
            }
            val arm = trs(body, ax, ay, az, rx = arx, rz = arz)
            draw(sphere, trs(arm, 0f, -0.13f, 0f, sx = 0.075f, sy = 0.15f, sz = 0.075f), mArm)
        }

        // cabeça atrasada pela mola (mundo → local)
        val cy = cos(sim.yaw); val sy = sin(sim.yaw)
        val lx = (sim.headX.x * cy - sim.headZ.x * sy) / U
        val lz = (sim.headX.x * sy + sim.headZ.x * cy) / U
        val headSq = (1f + (sq - 1f) * 0.6f)
        val head = trs(body, lx, 0.75f, lz, sx = 0.31f / sxz * (1f / sqrt(headSq)), sy = 0.31f / sq * headSq, sz = 0.31f / sxz * (1f / sqrt(headSq)))
        draw(sphere, head, mHead)
        headwear(head, sim.headAccessory)

        // rosto (na casca da esfera da cabeça)
        val open = (1f - sim.blink).coerceIn(0.1f, 1f)
        for (side in intArrayOf(-1, 1)) {
            val ex = side * 0.36f
            if (sim.happy || (greeter && shyAmt > 0.45f)) {
                draw(sphere, trs(head, ex, 0.14f, 0.93f, rz = -side * 12f, sx = 0.15f, sy = 0.045f, sz = 0.06f), eyeMat)
            } else {
                draw(sphere, trs(head, ex, 0.08f, 0.93f, sx = 0.14f, sy = 0.21f * open, sz = 0.08f), eyeMat)
                if (open > 0.5f) draw(sphere, trs(head, ex - side * 0.03f - 0.03f, 0.17f, 1.0f, sx = 0.055f, sy = 0.055f, sz = 0.03f), mShine)
            }
            draw(sphere, trs(head, side * 0.6f, -0.12f, 0.8f, sx = 0.15f, sy = 0.07f, sz = 0.05f), mBlush)
        }
        val mh = if (sim.happy) 0.12f else if (chatting && sim.speaking) 0.065f + abs(sin(sim.time * 9f)) * 0.06f else 0.08f
        draw(sphere, trs(head, 0f, -0.2f, 0.97f, sx = 0.13f, sy = mh, sz = 0.04f), mMouth)
        draw(sphere, trs(head, 0f, -0.24f, 1.0f, sx = 0.065f, sy = 0.035f, sz = 0.02f), mTongue)
    }

    private fun buildPortrait() {
        val actor = requireNotNull(mannequin)
        if (!greeter) {
            actor.color = sim.color
            actor.headAccessory = sim.headAccessory
        }
        if (!whiteBackdrop) {
            draw(cyl, trs(null, actor.x, -0.13f, actor.z, sx = 0.60f, sy = 0.10f, sz = 0.60f), mWhite)
            draw(cyl, trs(null, actor.x, -0.145f, actor.z, sx = 0.63f, sy = 0.04f, sz = 0.63f), mGlassMint)
        }
        updateJellyColors(actor.color)
        character(actor)
    }

    /** Small cached meshes, attached to the same deforming head matrix in both views. */
    private fun headwear(head: FloatArray, accessory: HeadAccessory) {
        when (accessory) {
            HeadAccessory.None -> Unit
            HeadAccessory.Cap -> {
                draw(hatDome, trs(head, ty = 0.38f, sx = 0.97f, sy = 0.78f, sz = 0.97f), mCap)
                draw(box(0.84f, 0.055f, 0.56f, 0.05f), trs(head, 0f, 0.40f, 0.83f, rx = -5f), mCapBrim)
                draw(sphere, trs(head, 0f, 1.18f, 0f, sx = 0.10f, sy = 0.06f, sz = 0.10f), mCapBrim)
            }
            HeadAccessory.Headphones -> {
                draw(headphoneBand, trs(head, ty = 0.05f, rx = -90f, sx = 1.10f, sy = 1.10f, sz = 1.10f), mHeadphone)
                for (side in intArrayOf(-1, 1)) {
                    draw(box(0.14f, 0.40f, 0.31f, 0.12f), trs(head, side * 0.96f, 0.02f, 0f), mCushion)
                    draw(box(0.13f, 0.37f, 0.29f, 0.11f), trs(head, side * 1.17f, 0.02f, 0f), mHeadphone)
                    draw(sphere, trs(head, side * 1.31f, 0.02f, 0f, sx = 0.025f, sy = 0.18f, sz = 0.15f), mHeadphoneAccent)
                }
            }
            HeadAccessory.Beanie -> {
                draw(hatDome, trs(head, ty = 0.35f, sx = 0.99f, sy = 1.0f, sz = 0.99f), mBeanie)
                draw(cyl, trs(head, ty = 0.28f, sx = 1.01f, sy = 0.22f, sz = 1.01f), mBeanieBand)
                draw(sphere, trs(head, 0f, 1.40f, 0f, sx = 0.19f, sy = 0.19f, sz = 0.19f), mBeanieBand)
            }
            HeadAccessory.Crown -> {
                draw(cyl, trs(head, ty = 0.48f, sx = 0.90f, sy = 0.24f, sz = 0.90f), mGold)
                for (i in 0..4) {
                    val angle = i * 2 * PI / 5
                    draw(box(0.13f, 0.26f, 0.10f, 0.04f), trs(head,
                        (sin(angle) * 0.83f).toFloat(), 0.86f, (cos(angle) * 0.83f).toFloat(),
                        ry = Math.toDegrees(angle).toFloat(), rz = 8f), mGold)
                }
            }
        }
    }

    companion object {
        /** Pixel art moderado: ~1,4 dp, entre o filtro original e a versão suave. */
        fun pixelFor(density: Float) = max(1, (1.4f * density).toInt())
        @Suppress("unused") private fun atanDeg(x: Float) = Math.toDegrees(atan(x).toDouble())
    }
}
