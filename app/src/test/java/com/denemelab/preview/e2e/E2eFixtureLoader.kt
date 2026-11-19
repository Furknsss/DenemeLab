package com.denemelab.preview.e2e

import com.denemelab.preview.AtlasNet
import com.denemelab.preview.AtlasProgram
import com.denemelab.preview.ExamJsonCodec
import com.denemelab.preview.ExamRecord
import com.denemelab.preview.FocusCompletion
import com.denemelab.preview.FocusJournal
import com.denemelab.preview.QuestionJsonCodec
import com.denemelab.preview.QuestionRecord
import com.denemelab.preview.ScannedWord
import com.denemelab.preview.TargetRecord
import com.denemelab.preview.YokAtlasCatalog
import org.json.JSONArray
import org.json.JSONObject

data class OcrFixtureData(
    val description: String,
    val publisher: String,
    val examType: String,
    val track: String,
    val layout: String,
    val imageWidth: Int,
    val bufferWidth: Int,
    val bufferHeight: Int,
    val rotationDegrees: Int,
    val uprightWidth: Int,
    val rawText: String,
    val words: List<ScannedWord>,
    val expected: JSONObject
)

data class YokAtlasFixtureEntry(
    val key: String,
    val rawRecord: JSONObject,
    val program: AtlasProgram,
    val atlasNet: AtlasNet
)

data class ScenarioFixtureData(
    val description: String,
    val root: JSONObject,
    val exams: List<ExamRecord>,
    val questions: List<QuestionRecord>,
    val focusCompletions: List<FocusCompletion>,
    val target: TargetRecord,
    val expected: JSONObject
)

object E2eFixtureLoader {

    fun loadText(relativePath: String): String {
        val normalized = relativePath.removePrefix("/").removePrefix("e2e/")
        val resourcePath = "e2e/$normalized"
        val stream = E2eFixtureLoader::class.java.classLoader?.getResourceAsStream(resourcePath)
            ?: throw IllegalStateException("E2E fixture not found on classpath: $resourcePath")
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    fun loadJson(relativePath: String): JSONObject =
        JSONObject(loadText(relativePath))

    fun loadOcrFixture(relativePath: String): OcrFixtureData {
        val root = loadJson(relativePath)
        val wordsArray = root.optJSONArray("words") ?: JSONArray()
        val words = (0 until wordsArray.length()).map { idx ->
            val w = wordsArray.getJSONObject(idx)
            ScannedWord(
                value = w.getString("value"),
                centerX = w.getDouble("centerX").toFloat(),
                centerY = w.getDouble("centerY").toFloat()
            )
        }
        val imageWidth = root.optInt("imageWidth", 1000)
        return OcrFixtureData(
            description = root.optString("description"),
            publisher = root.optString("publisher"),
            examType = root.optString("examType", "TYT"),
            track = root.optString("track", ""),
            layout = root.optString("layout", "1col"),
            imageWidth = imageWidth,
            bufferWidth = root.optInt("bufferWidth", imageWidth),
            bufferHeight = root.optInt("bufferHeight", 1200),
            rotationDegrees = root.optInt("rotationDegrees", 0),
            uprightWidth = root.optInt("uprightWidth", imageWidth),
            rawText = root.optString("rawText"),
            words = words,
            expected = root.optJSONObject("expected") ?: JSONObject()
        )
    }

    fun loadYokAtlasPrograms(): Map<String, YokAtlasFixtureEntry> {
        val root = loadJson("yokatlas/yokatlas_sample_programs.json")
        val arr = root.getJSONArray("programs")
        val out = linkedMapOf<String, YokAtlasFixtureEntry>()
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val key = item.getString("key")
            val rawRecord = item.getJSONObject("rawRecord")
            val program = YokAtlasCatalog.parseProgramRecord(rawRecord)
                ?: throw IllegalStateException("Failed to parse YokAtlas sample program: $key")
            val netObj = item.getJSONObject("atlasNet")
            val netsJson = netObj.getJSONObject("nets")
            val netsMap = linkedMapOf<String, Double>()
            val netKeys = netsJson.keys()
            while (netKeys.hasNext()) {
                val k = netKeys.next()
                netsMap[k] = netsJson.getDouble(k)
            }
            val atlasNet = AtlasNet(
                year = netObj.getInt("year"),
                programCode = netObj.getLong("programCode"),
                obp = if (netObj.has("obp") && !netObj.isNull("obp")) netObj.getDouble("obp") else null,
                nets = netsMap
            )
            out[key] = YokAtlasFixtureEntry(key, rawRecord, program, atlasNet)
        }
        return out
    }

    fun loadScenario(relativePath: String): ScenarioFixtureData {
        val root = loadJson(relativePath)
        val exams = root.optJSONArray("exams")?.let { ExamJsonCodec.decode(it.toString()) }.orEmpty()
        val questions = root.optJSONArray("questions")?.let { QuestionJsonCodec.decode(it.toString()) }.orEmpty()
        val focusList = mutableListOf<FocusCompletion>()
        root.optJSONArray("focusCompletions")?.let {
            focusList.addAll(FocusJournal.decode(it.toString()))
        }
        root.optJSONObject("focusCompletion")?.let { single ->
            focusList.addAll(FocusJournal.decode(JSONArray().put(single).toString()))
        }
        val targetObj = root.optJSONObject("target")
        val target = if (targetObj != null) {
            TargetRecord(
                university = targetObj.optString("university"),
                department = targetObj.optString("department"),
                targetRank = targetObj.optString("targetRank"),
                schoolGrade = targetObj.optString("schoolGrade"),
                programCode = targetObj.optLong("programCode", 0L),
                universityType = targetObj.optString("universityType"),
                language = targetObj.optString("language"),
                scholarship = targetObj.optString("scholarship"),
                scoreType = targetObj.optString("scoreType"),
                brokenObp = targetObj.optBoolean("brokenObp", false)
            )
        } else {
            TargetRecord()
        }
        return ScenarioFixtureData(
            description = root.optString("description"),
            root = root,
            exams = exams,
            questions = questions,
            focusCompletions = focusList,
            target = target,
            expected = root.optJSONObject("expected") ?: JSONObject()
        )
    }
}
