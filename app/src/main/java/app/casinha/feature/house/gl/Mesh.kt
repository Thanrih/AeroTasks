package app.casinha.feature.house.gl

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Malha na GPU: posição (3) + normal (3), índices de 16 bits. */
class Mesh(vertices: FloatArray, indices: ShortArray) {
    private val vbo: Int
    private val ibo: Int
    val count = indices.size

    init {
        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        vbo = ids[0]; ibo = ids[1]
        val vb = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(vertices)
        vb.position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vb, GLES30.GL_STATIC_DRAW)
        val ib = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().put(indices)
        ib.position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, ib, GLES30.GL_STATIC_DRAW)
    }

    fun draw() {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_SHORT, 0)
    }

    fun release() {
        GLES30.glDeleteBuffers(2, intArrayOf(vbo, ibo), 0)
    }
}

/** Monta malhas procedurais (tudo arredondado: visual de plástico/argila). */
class MeshBuilder {
    private val v = ArrayList<Float>()
    private val idx = ArrayList<Short>()
    private val vertexCount get() = v.size / 6

    fun vertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float): Int {
        val l = sqrt(nx * nx + ny * ny + nz * nz).takeIf { it > 1e-6f } ?: 1f
        v += x; v += y; v += z; v += nx / l; v += ny / l; v += nz / l
        return vertexCount - 1
    }

    fun tri(a: Int, b: Int, c: Int) { idx += a.toShort(); idx += b.toShort(); idx += c.toShort() }

    fun build() = Mesh(v.toFloatArray(), idx.toShortArray())

    companion object {
        /**
         * Superfície de revolução em torno de Y. [profile] = pares (raio, y) de baixo para cima.
         * [arc] < 2π faz só um pedaço (ex.: parede curva).
         */
        fun lathe(profile: List<Pair<Float, Float>>, segments: Int = 24, arcStart: Float = 0f, arc: Float = (2 * PI).toFloat()): Mesh {
            val b = MeshBuilder()
            val full = arc >= (2 * PI).toFloat() - 1e-3f
            val cols = if (full) segments else segments + 1
            val n = profile.size
            for (i in 0 until n) {
                val (r, y) = profile[i]
                val (r0, y0) = profile[maxOf(i - 1, 0)]
                val (r1, y1) = profile[minOf(i + 1, n - 1)]
                val tr = r1 - r0
                val ty = y1 - y0
                // normal 2D apontando para fora: (dy, -dr)
                val nr = ty
                val ny = -tr
                for (s in 0 until cols) {
                    val a = arcStart + arc * s / segments
                    val c = cos(a); val sn = sin(a)
                    b.vertex(r * c, y, r * sn, nr * c, ny, nr * sn)
                }
            }
            for (i in 0 until n - 1) for (s in 0 until segments) {
                val s1 = if (full) (s + 1) % segments else s + 1
                val a = i * cols + s
                val bb = i * cols + s1
                val c = (i + 1) * cols + s
                val d = (i + 1) * cols + s1
                b.tri(a, c, bb); b.tri(bb, c, d)
            }
            return b.build()
        }

        fun sphere(lat: Int = 14, lon: Int = 22): Mesh {
            val prof = (0..lat).map { i ->
                val t = -PI / 2 + PI * i / lat
                cos(t).toFloat() to sin(t).toFloat()
            }
            return lathe(prof, lon)
        }

        /** Cilindro de raio 1, altura 1 (y 0..1), com quinas arredondadas de raio [e]. */
        fun roundedCylinder(e: Float = 0.15f, segments: Int = 24): Mesh {
            val p = ArrayList<Pair<Float, Float>>()
            p += 0f to 0f
            p += (1f - e) * 0.5f to 0f
            for (i in 0..4) {
                val a = -PI / 2 + PI / 2 * i / 4
                p += (1f - e + e * cos(a)).toFloat() to (e + e * sin(a)).toFloat()
            }
            for (i in 0..4) {
                val a = PI / 2 * i / 4
                p += (1f - e + e * cos(a)).toFloat() to (1f - e + e * sin(a)).toFloat()
            }
            p += (1f - e) * 0.5f to 1f
            p += 0f to 1f
            return lathe(p, segments)
        }

        /**
         * Caixa com meias-dimensões (hx, hy, hz) e cantos de raio r, centrada na origem.
         * As quinas saem de projetar a grade do cubo sobre a caixa interna.
         */
        fun roundedBox(hx: Float, hy: Float, hz: Float, r: Float, seg: Int = 3): Mesh {
            val b = MeshBuilder()
            val rr = minOf(r, hx, hy, hz) * 0.999f
            fun samples(h: Float): FloatArray {
                val out = FloatArray((seg + 1) * 2)
                for (i in 0..seg) {
                    out[i] = -h + rr * i / seg
                    out[seg + 1 + i] = h - rr + rr * i / seg
                }
                return out
            }
            val sx = samples(hx); val sy = samples(hy); val sz = samples(hz)
            val ix = hx - rr; val iy = hy - rr; val iz = hz - rr
            fun add(cx: Float, cy: Float, cz: Float): Int {
                val px = cx.coerceIn(-ix, ix); val py = cy.coerceIn(-iy, iy); val pz = cz.coerceIn(-iz, iz)
                var nx = cx - px; var ny = cy - py; var nz = cz - pz
                val l = sqrt(nx * nx + ny * ny + nz * nz)
                if (l < 1e-6f) { nx = 0f; ny = 1f; nz = 0f } else { nx /= l; ny /= l; nz /= l }
                return b.vertex(px + nx * rr, py + ny * rr, pz + nz * rr, nx, ny, nz)
            }
            // 6 faces: (eixo u, eixo v, fixo) — ordem de vértices com normal para fora
            fun face(us: FloatArray, vs: FloatArray, map: (Float, Float) -> Triple<Float, Float, Float>, flip: Boolean) {
                val base = IntArray(us.size * vs.size)
                for (j in vs.indices) for (i in us.indices) {
                    val (x, y, z) = map(us[i], vs[j])
                    base[j * us.size + i] = add(x, y, z)
                }
                for (j in 0 until vs.size - 1) for (i in 0 until us.size - 1) {
                    val a = base[j * us.size + i]; val c = base[j * us.size + i + 1]
                    val d = base[(j + 1) * us.size + i]; val e = base[(j + 1) * us.size + i + 1]
                    if (flip) { b.tri(a, d, c); b.tri(c, d, e) } else { b.tri(a, c, d); b.tri(c, e, d) }
                }
            }
            face(sx, sy, { u, w -> Triple(u, w, hz) }, false)
            face(sx, sy, { u, w -> Triple(u, w, -hz) }, true)
            face(sz, sy, { u, w -> Triple(hx, w, u) }, true)
            face(sz, sy, { u, w -> Triple(-hx, w, u) }, false)
            face(sx, sz, { u, w -> Triple(u, hy, w) }, true)
            face(sx, sz, { u, w -> Triple(u, -hy, w) }, false)
            return b.build()
        }

        /** Faixa curva vertical (vidro curvo): raio [r], altura 0..[h], ângulos [a0]..[a1]. */
        fun arcStrip(r: Float, h: Float, a0: Float, a1: Float, segments: Int = 24): Mesh =
            lathe(listOf(r to 0f, r to h), segments, a0, a1 - a0)

        /** Setor de disco no plano y=0 (para a piscina dentro da curva de vidro). */
        fun sector(r: Float, a0: Float, a1: Float, segments: Int = 24): Mesh {
            val b = MeshBuilder()
            val c = b.vertex(0f, 0f, 0f, 0f, 1f, 0f)
            for (s in 0..segments) {
                val a = a0 + (a1 - a0) * s / segments
                b.vertex(r * cos(a), 0f, r * sin(a), 0f, 1f, 0f)
            }
            for (s in 0 until segments) b.tri(c, c + 2 + s, c + 1 + s)
            return b.build()
        }

        fun quad(half: Float): Mesh {
            val b = MeshBuilder()
            val a = b.vertex(-half, 0f, -half, 0f, 1f, 0f)
            b.vertex(half, 0f, -half, 0f, 1f, 0f)
            b.vertex(half, 0f, half, 0f, 1f, 0f)
            b.vertex(-half, 0f, half, 0f, 1f, 0f)
            b.tri(a, a + 2, a + 1); b.tri(a, a + 3, a + 2)
            return b.build()
        }
    }
}
