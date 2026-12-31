package dev.qwenoffline.ai

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.json.JSONArray
import org.json.JSONObject

/**
 * Small, versioned, private app-storage snapshot for the whiteboard.
 * Writes are atomic at the SharedPreferences file level and never require broad storage access.
 */
internal class BoardPersistence(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("qwen_board_v1", Context.MODE_PRIVATE)

    fun load(): List<BoardStroke> {
        val raw = preferences.getString(KEY_DOCUMENT, null) ?: return emptyList()
        return runCatching {
            val root = JSONObject(raw)
            require(root.optInt("version", -1) == FORMAT_VERSION)
            val strokes = root.getJSONArray("strokes")
            buildList {
                for (index in 0 until minOf(strokes.length(), MAX_STROKES)) {
                    val item = strokes.getJSONObject(index)
                    val pointsJson = item.getJSONArray("points")
                    val points = buildList {
                        for (pointIndex in 0 until minOf(pointsJson.length(), MAX_POINTS_PER_STROKE)) {
                            val pair = pointsJson.getJSONArray(pointIndex)
                            if (pair.length() >= 2) {
                                val x = pair.optDouble(0, Double.NaN).toFloat()
                                val y = pair.optDouble(1, Double.NaN).toFloat()
                                if (x.isFinite() && y.isFinite() && x in 0f..100_000f && y in 0f..100_000f) {
                                    add(Offset(x, y))
                                }
                            }
                        }
                    }
                    val width = item.optDouble("width", 5.0).toFloat().coerceIn(1f, 64f)
                    if (points.size >= 2) add(BoardStroke(points, Color(item.optInt("color", 0xFF6D63E8.toInt())), width))
                }
            }
        }.getOrElse { emptyList() }
    }

    fun save(strokes: List<BoardStroke>): Boolean = runCatching {
        val root = JSONObject().put("version", FORMAT_VERSION)
        val array = JSONArray()
        strokes.takeLast(MAX_STROKES).forEach { stroke ->
            val points = JSONArray()
            stroke.points.take(MAX_POINTS_PER_STROKE).forEach { point ->
                points.put(JSONArray().put(point.x.toDouble()).put(point.y.toDouble()))
            }
            array.put(
                JSONObject()
                    .put("color", stroke.color.toArgb())
                    .put("width", stroke.width.coerceIn(1f, 64f).toDouble())
                    .put("points", points)
            )
        }
        root.put("strokes", array)
        preferences.edit().putString(KEY_DOCUMENT, root.toString()).commit()
    }.getOrDefault(false)

    fun clear(): Boolean = preferences.edit().remove(KEY_DOCUMENT).commit()

    companion object {
        private const val KEY_DOCUMENT = "document"
        private const val FORMAT_VERSION = 1
        private const val MAX_STROKES = 20_000
        private const val MAX_POINTS_PER_STROKE = 20_000
    }
}
