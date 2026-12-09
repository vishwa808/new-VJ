package com.example.util

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiAdvisorService"
private const val DEFAULT_GEMINI_MODEL = "gemini-3.8-flash"
private const val AI_TIMEOUT_MS = 60_000L

data class GeminiShopSuggestion(
    val shopName: String,
    val ownerName: String,
    val phone: String,
    val address: String,
    val suggestedRoute: String,
    val shopCategory: String,
    val estimatedDailyCrates: Int,
    val retailerPitchTamil: String,
    val retailerPitchEnglish: String
)

/**
 * Service integrating Gemini 3.8 Flash via Firebase AI Logic (`Firebase.ai`) and App Check
 * (no client-side API key required) to power retailer onboarding, route expansion insights,
 * and reusable unary/streaming AI queries for VJ Agency.
 */
object GeminiBusinessAdvisorService {

    private val shopSuggestionSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "shopName" to Schema.string(description = "Standardized clean retail business name"),
                "ownerName" to Schema.string(description = "Proprietor or primary contact name"),
                "phone" to Schema.string(description = "Extracted 10-digit Indian mobile number or empty string"),
                "address" to Schema.string(description = "Clean standardized shop address with landmark"),
                "suggestedRoute" to Schema.string(description = "Best matching delivery beat route"),
                "shopCategory" to Schema.string(description = "Shop type such as Tea Stall, Bakery, Provision Store, Supermarket, or Dairy Booth"),
                "estimatedDailyCrates" to Schema.integer(description = "Estimated daily dairy tray demand between 1 and 20"),
                "retailerPitchTamil" to Schema.string(description = "Short 1-2 sentence convincing Tamil pitch for the retailer"),
                "retailerPitchEnglish" to Schema.string(description = "Short 1-2 sentence convincing English pitch for the retailer")
            ),
            optionalProperties = listOf("phone")
        )
    }

    // Lazy initialization so Firebase.ai is only evaluated after MainActivity.onCreate() installs App Check
    private val geminiModel by lazy {
        Firebase.ai.generativeModel(modelName = DEFAULT_GEMINI_MODEL)
    }

    private val structuredShopModel by lazy {
        Firebase.ai.generativeModel(
            modelName = DEFAULT_GEMINI_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = shopSuggestionSchema
            }
        )
    }

    /**
     * Reusable unary text generation via Firebase AI Logic with realistic 60s timeout
     * and cooperative coroutine cancellation handling.
     */
    suspend fun generateResponse(userInput: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanPrompt = userInput.trim()
        if (cleanPrompt.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Prompt cannot be blank."))
        }
        try {
            val response = withTimeout(AI_TIMEOUT_MS) {
                geminiModel.generateContent(cleanPrompt)
            }
            val text = response.text?.trim()
            if (!text.isNullOrBlank()) {
                Result.success(text)
            } else {
                Result.failure(IllegalStateException("Gemini returned an empty response."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Firebase AI generation timed out after ${AI_TIMEOUT_MS / 1000}s", e)
            Result.failure(IllegalStateException("AI request timed out after 60 seconds. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI generation failed", e)
            Result.failure(e)
        }
    }

    /**
     * Reusable streaming response Flow via Firebase AI Logic to minimize Time-to-First-Token.
     */
    fun generateResponseStream(userInput: String): Flow<String> = flow {
        val cleanPrompt = userInput.trim()
        require(cleanPrompt.isNotBlank()) { "Prompt cannot be blank." }
        val accumulated = StringBuilder()
        withTimeout(AI_TIMEOUT_MS) {
            geminiModel.generateContentStream(cleanPrompt).collect { chunk ->
                val part = chunk.text.orEmpty()
                if (part.isNotEmpty()) {
                    accumulated.append(part)
                    emit(accumulated.toString())
                }
            }
        }
    }.catch { err ->
        if (err is CancellationException && err !is TimeoutCancellationException) {
            throw err
        }
        Log.e(TAG, "Firebase AI streaming failed", err)
        throw err
    }.flowOn(Dispatchers.IO)

    /**
     * Parses unstructured shop notes or voice transcription into structured retailer details
     * using Firebase AI Logic structured JSON output (`Schema.obj`).
     */
    suspend fun parseAndSuggestShop(
        rawNotes: String,
        existingRoutes: List<String>
    ): GeminiShopSuggestion = withContext(Dispatchers.IO) {
        if (rawNotes.isBlank()) {
            return@withContext fallbackSuggestion("New Retailer", existingRoutes)
        }

        val routesContext = existingRoutes.joinToString(", ")
        val prompt = """
            You are the Chief Distribution Officer for VJ Agency, a dairy products distributor in Tamil Nadu, India.
            A delivery executive or sales admin is adding a new retail shop.

            Raw notes:
            "$rawNotes"

            Existing delivery routes: [$routesContext]

            Extract or infer the shop name, owner name, 10-digit Indian phone (if mentioned),
            clean address with landmark, best matching route from existing routes, shop category,
            estimated daily crates (1-20), and concise Tamil and English retailer pitches.
        """.trimIndent()

        try {
            val response = withTimeout(AI_TIMEOUT_MS) {
                structuredShopModel.generateContent(prompt)
            }
            val jsonString = response.text?.trim()
                ?: throw IllegalStateException("Gemini returned an empty JSON payload.")

            // Direct JSON parsing guaranteed by responseMimeType + responseSchema
            val json = JSONObject(jsonString)
            GeminiShopSuggestion(
                shopName = json.optString("shopName", "Sri New Retailer").ifBlank { "Sri New Retailer" },
                ownerName = json.optString("ownerName", "Store Owner").ifBlank { "Store Owner" },
                phone = json.optString("phone", "").filter { it.isDigit() }.takeLast(10),
                address = json.optString("address", "Beat Area"),
                suggestedRoute = json.optString("suggestedRoute", existingRoutes.firstOrNull() ?: "Route 1: Central Beat"),
                shopCategory = json.optString("shopCategory", "General Store"),
                estimatedDailyCrates = json.optInt("estimatedDailyCrates", 2).coerceIn(1, 20),
                retailerPitchTamil = json.optString("retailerPitchTamil", "ஆரோக்கியா பால் வாங்குங்கள் - அதிக லாபம் மற்றும் உடனுக்குடன் டெலிவரி!"),
                retailerPitchEnglish = json.optString("retailerPitchEnglish", "Partner with VJ Agency for fresh early-morning dairy supply, cold-chain assurance, and strong retailer margins.")
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini structured shop parsing timed out after 60s", e)
            fallbackSuggestion(rawNotes, existingRoutes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini structured shop parsing failed: ${e.message}", e)
            fallbackSuggestion(rawNotes, existingRoutes)
        }
    }

    /**
     * Generates tailored customer expansion strategies to onboard more shops for VJ Agency.
     */
    suspend fun generateExpansionStrategy(
        totalShops: Int,
        routes: List<String>,
        totalOrdersCount: Int
    ): String = withContext(Dispatchers.IO) {
        val prompt = """
            You are a Senior FMCG Distribution Consultant advising Vijay Sharma, owner of VJ Agency (dairy products distributor in Tamil Nadu).
            Currently, VJ Agency has:
            - Active Customer Shops: $totalShops
            - Active Beats: ${routes.joinToString("; ")}
            - Orders fulfilled: $totalOrdersCount

            Provide a crisp, high-impact Customer Expansion Blueprint:
            1. Target High-Volume Customer Segments to Onboard (Tea Stalls, Sweet Bakeries, Apartment Resident Associations).
            2. Immediate Beat Expansion Plan: How delivery executives can scout 5 new shops daily along existing routes without adding fuel cost.
            3. Margin Pitch Script (Tamil & English) highlighting tray/cup variety (Milk, Curd, Paneer, Buttermilk).
            4. Retailer Retention Tactics: Cold-chain replacement guarantee & immediate cash receipt billing.

            Keep formatting clean with bullet points and bold headers.
        """.trimIndent()

        try {
            val response = withTimeout(AI_TIMEOUT_MS) {
                geminiModel.generateContent(prompt)
            }
            response.text?.takeIf { it.isNotBlank() }
                ?: defaultExpansionStrategy(totalShops)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini expansion strategy timed out after 60s", e)
            defaultExpansionStrategy(totalShops)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini expansion strategy failed: ${e.message}", e)
            defaultExpansionStrategy(totalShops)
        }
    }

    private fun fallbackSuggestion(rawNotes: String, routes: List<String>): GeminiShopSuggestion {
        val words = rawNotes.split(" ", ",", "\n").filter { it.isNotBlank() }
        val digits = rawNotes.filter { it.isDigit() }
        val phone = if (digits.length >= 10) digits.takeLast(10) else ""
        val route = routes.firstOrNull() ?: "Route 1: Central Beat"

        return GeminiShopSuggestion(
            shopName = if (words.isNotEmpty()) words.take(3).joinToString(" ") else "New Dairy Retailer",
            ownerName = "Proprietor",
            phone = phone,
            address = "Local Beat Area",
            suggestedRoute = route,
            shopCategory = "Retail Provisions",
            estimatedDailyCrates = 2,
            retailerPitchTamil = "ஆரோக்கியா பாலின் தரம் மற்றும் விஜே ஏஜென்சியின் உடனடி டெலிவரி உங்கள் வாடிக்கையாளர்களை அதிகரிக்கும்!",
            retailerPitchEnglish = "Fresh early-morning dairy delivery with flexible tray & cup pack sizes and dependable retailer margins."
        )
    }

    private fun defaultExpansionStrategy(totalShops: Int): String {
        return """
            🚀 **VJ AGENCY — 30-DAY CUSTOMER ACQUISITION STRATEGY**
            *Target: Expand from $totalShops to ${totalShops + 40} Active Retailers*

            **1. High-Value Customer Segments to Target Immediately:**
            • **Local Tea Stalls & Tiffin Centers:** High daily velocity on 500ML Full Cream & Standardized Milk trays (28 pcs/tray) and 100ML packs (108 pcs/tray).
            • **Bakeries & Sweet Stalls:** Consistent demand for 500ML Curd (24 pcs/tray) and 200G Paneer (12 pcs/tray).
            • **Apartment Corner Marts:** Full assortment including 75ML/200ML/400ML Curd Cups and 140ML/180ML Buttermilk.

            **2. Daily 5-Shop Scouting Protocol for Delivery Staff:**
            • Every delivery executive identifies and speaks to 2 new prospective shops before morning beat closure.
            • Pin new shop locations via OpenStreetMap during onboarding in the Staff App.

            **3. Retailer Switch Pitch (Tamil & English):**
            • *தமிழ்:* "விஜே ஏஜென்சி மூலம் குளிர்பதன வாகனத்தில் உங்கள் கடைக்கே உடனுக்குடன் விநியோகிக்கப்படுகிறது. வாடிக்கையாளர் நன்மதிப்பு மற்றும் அதிகபட்ச சில்லறை லாபம் உறுதி!"
            • *English:* "Direct cold-chain delivery at 5:00 AM daily with product-specific tray sizes and transparent billing."

            **4. Retention Guarantee:**
            • Instant WhatsApp invoice on delivery creates complete billing transparency.
            • Admin-approved instant replacement for transit pouch bursts.
        """.trimIndent()
    }
}
