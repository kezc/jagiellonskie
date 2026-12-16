package com.wojtek.jagiellonskie

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class RecordedHttpRequest(
    val method: HttpMethod,
    val path: String,
    val query: String,
    val hasBearerAuth: Boolean,
)

/**
 * Stateful in-memory fake of Supabase Auth + Postgrest REST APIs driven by Ktor [MockEngine].
 * Exercises real supabase-kt serialization, query parameters, HTTP methods, and error handling
 * without ever touching a real network.
 */
class FakeSupabaseHttpServer(
    private val validAccounts: Map<String, String> = mapOf(
        "wojtek@dom.pl" to "123456",
        "partner@dom.pl" to "654321",
    ),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    var offline: Boolean = false
    private val _requestsFlow = MutableStateFlow<List<RecordedHttpRequest>>(emptyList())
    val requestsFlow: StateFlow<List<RecordedHttpRequest>> = _requestsFlow.asStateFlow()
    val recordedRequests: List<RecordedHttpRequest> get() = _requestsFlow.value

    val shoppingItems = mutableListOf<JsonObject>()
    val recipes = mutableListOf<JsonObject>()
    val recipeIngredients = mutableListOf<JsonObject>()

    private var seq = 1

    fun createClient(): SupabaseClient {
        val engine = MockEngine { request -> handle(request) }
        return createSupabaseClient(
            supabaseUrl = "https://mock.supabase.co",
            supabaseKey = "sb_publishable_mock_key",
        ) {
            httpEngine = engine
            install(Auth) {
                configurePlatformForTests()
                sessionManager = MemorySessionManager()
                codeVerifierCache = MemoryCodeVerifierCache()
                autoLoadFromStorage = false
                autoSaveToStorage = false
                alwaysAutoRefresh = false
            }
            install(Postgrest)
        }
    }

    private fun MockRequestHandleScope.handle(request: HttpRequestData): HttpResponseData {
        val path = request.url.encodedPath
        val query = request.url.encodedQuery
        val authHeader = request.headers[HttpHeaders.Authorization].orEmpty()

        val response = if (offline) {
            respond(
                content = """{"message":"Service Unavailable"}""",
                status = HttpStatusCode.ServiceUnavailable,
                headers = jsonHeaders,
            )
        } else {
            when {
                path.endsWith("/auth/v1/otp") -> handleSendOtp(request)
                path.endsWith("/auth/v1/verify") -> handleVerifyOtp(request)
                path.endsWith("/auth/v1/logout") -> respond("", HttpStatusCode.NoContent, jsonHeaders)
                path.endsWith("/rest/v1/shopping_items") -> handleShoppingItems(request)
                path.endsWith("/rest/v1/recipes") -> handleRecipes(request)
                path.endsWith("/rest/v1/recipe_ingredients") -> handleRecipeIngredients(request)
                else -> respond(
                    content = """{"message":"Unhandled mock endpoint: $path"}""",
                    status = HttpStatusCode.NotFound,
                    headers = jsonHeaders,
                )
            }
        }

        _requestsFlow.update { current ->
            current + RecordedHttpRequest(
                method = request.method,
                path = path,
                query = query,
                hasBearerAuth = authHeader.startsWith("Bearer "),
            )
        }
        return response
    }

    private fun MockRequestHandleScope.handleSendOtp(request: HttpRequestData): HttpResponseData {
        val body = readBodyJson(request).jsonObject
        val email = body["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val createUser = body["create_user"]?.jsonPrimitive?.booleanOrNull ?: true

        if (email !in validAccounts) {
            return if (!createUser) {
                respond(
                    content = """{"code":422,"error_code":"signup_disabled","msg":"Signups not allowed for otp"}""",
                    status = HttpStatusCode.UnprocessableEntity,
                    headers = jsonHeaders,
                )
            } else {
                respond("{}", HttpStatusCode.OK, jsonHeaders)
            }
        }
        return respond("{}", HttpStatusCode.OK, jsonHeaders)
    }

    private fun MockRequestHandleScope.handleVerifyOtp(request: HttpRequestData): HttpResponseData {
        val body = readBodyJson(request).jsonObject
        val email = body["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val token = body["token"]?.jsonPrimitive?.contentOrNull.orEmpty()

        if (validAccounts[email] != token) {
            return respond(
                content = """{"code":403,"error_code":"otp_expired","msg":"Token has expired or is invalid"}""",
                status = HttpStatusCode.Forbidden,
                headers = jsonHeaders,
            )
        }

        val userId = "user-${email.substringBefore('@')}"
        val payload = buildJsonObject {
            put("access_token", "mock-jwt-access-token-$userId")
            put("token_type", "bearer")
            put("expires_in", 3600)
            put("refresh_token", "mock-refresh-token-$userId")
            put(
                "user",
                buildJsonObject {
                    put("id", userId)
                    put("aud", "authenticated")
                    put("role", "authenticated")
                    put("email", email)
                },
            )
        }
        return respond(payload.toString(), HttpStatusCode.OK, jsonHeaders)
    }

    private fun MockRequestHandleScope.handleShoppingItems(request: HttpRequestData): HttpResponseData =
        when (request.method) {
            HttpMethod.Get -> {
                respond(JsonArray(shoppingItems).toString(), HttpStatusCode.OK, jsonHeaders)
            }

            HttpMethod.Post -> {
                val parsed = readBodyJson(request)
                val inputs = when (parsed) {
                    is JsonArray -> parsed.map { it.jsonObject }
                    is JsonObject -> listOf(parsed)
                    else -> emptyList()
                }
                val created = inputs.map { input ->
                    val n = seq++
                    val ts = timestamp(n)
                    buildJsonObject {
                        put("id", "srv-shop-$n")
                        put("name", input["name"] ?: JsonPrimitive(""))
                        put("amount", input["amount"] ?: JsonNull)
                        put("unit", input["unit"] ?: JsonNull)
                        put("category", input["category"] ?: JsonNull)
                        put("is_checked", input["is_checked"] ?: JsonPrimitive(false))
                        put("source_recipe_id", input["source_recipe_id"] ?: JsonNull)
                        put("source_recipe_title", input["source_recipe_title"] ?: JsonNull)
                        put("created_at", ts)
                        put("updated_at", ts)
                    }
                }
                shoppingItems.addAll(0, created)
                respondPostgrest(request, created, HttpStatusCode.Created)
            }

            HttpMethod.Patch -> {
                val idFilter = eqFilter(request, "id")
                val patch = readBodyJson(request).jsonObject
                val updatedRows = mutableListOf<JsonObject>()
                val ts = timestamp(seq++)

                for (i in shoppingItems.indices) {
                    val row = shoppingItems[i]
                    if (idFilter == null || row["id"]?.jsonPrimitive?.contentOrNull == idFilter) {
                        val merged = buildJsonObject {
                            row.forEach { (k, v) -> put(k, v) }
                            patch.forEach { (k, v) -> put(k, v) }
                            put("updated_at", ts)
                        }
                        shoppingItems[i] = merged
                        updatedRows += merged
                    }
                }
                respondPostgrest(request, updatedRows, HttpStatusCode.OK)
            }

            HttpMethod.Delete -> {
                val idFilter = eqFilter(request, "id")
                val checkedFilter = eqFilter(request, "is_checked")?.toBooleanStrictOrNull()
                shoppingItems.removeAll { row ->
                    val matchesId = idFilter == null || row["id"]?.jsonPrimitive?.contentOrNull == idFilter
                    val matchesChecked = checkedFilter == null || row["is_checked"]?.jsonPrimitive?.booleanOrNull == checkedFilter
                    matchesId && matchesChecked
                }
                respond("", HttpStatusCode.NoContent, jsonHeaders)
            }

            else -> respond("", HttpStatusCode.MethodNotAllowed, jsonHeaders)
        }

    private fun MockRequestHandleScope.handleRecipes(request: HttpRequestData): HttpResponseData =
        when (request.method) {
            HttpMethod.Get -> {
                val enriched = recipes.map { recipe ->
                    val recipeId = recipe["id"]?.jsonPrimitive?.contentOrNull
                    val nested = recipeIngredients.filter {
                        it["recipe_id"]?.jsonPrimitive?.contentOrNull == recipeId
                    }
                    buildJsonObject {
                        recipe.forEach { (k, v) -> put(k, v) }
                        put("recipe_ingredients", JsonArray(nested))
                    }
                }
                respond(JsonArray(enriched).toString(), HttpStatusCode.OK, jsonHeaders)
            }

            HttpMethod.Post -> {
                val parsed = readBodyJson(request)
                val inputs = if (parsed is JsonArray) parsed.map { it.jsonObject } else listOf(parsed.jsonObject)
                val created = inputs.map { input ->
                    val n = seq++
                    val ts = timestamp(n)
                    buildJsonObject {
                        put("id", "srv-recipe-$n")
                        put("title", input["title"] ?: JsonPrimitive(""))
                        put("source_url", input["source_url"] ?: JsonNull)
                        put("notes", input["notes"] ?: JsonNull)
                        put("created_at", ts)
                        put("updated_at", ts)
                    }
                }
                recipes.addAll(0, created)
                respondPostgrest(request, created, HttpStatusCode.Created)
            }

            HttpMethod.Patch -> {
                val idFilter = eqFilter(request, "id")
                val patch = readBodyJson(request).jsonObject
                val updatedRows = mutableListOf<JsonObject>()
                val ts = timestamp(seq++)
                for (i in recipes.indices) {
                    val row = recipes[i]
                    if (idFilter == null || row["id"]?.jsonPrimitive?.contentOrNull == idFilter) {
                        val merged = buildJsonObject {
                            row.forEach { (k, v) -> put(k, v) }
                            patch.forEach { (k, v) -> put(k, v) }
                            put("updated_at", ts)
                        }
                        recipes[i] = merged
                        updatedRows += merged
                    }
                }
                respondPostgrest(request, updatedRows, HttpStatusCode.OK)
            }

            HttpMethod.Delete -> {
                val idFilter = eqFilter(request, "id")
                recipes.removeAll { it["id"]?.jsonPrimitive?.contentOrNull == idFilter }
                recipeIngredients.removeAll { it["recipe_id"]?.jsonPrimitive?.contentOrNull == idFilter }
                respond("", HttpStatusCode.NoContent, jsonHeaders)
            }

            else -> respond("", HttpStatusCode.MethodNotAllowed, jsonHeaders)
        }

    private fun MockRequestHandleScope.handleRecipeIngredients(request: HttpRequestData): HttpResponseData =
        when (request.method) {
            HttpMethod.Post -> {
                val parsed = readBodyJson(request)
                val inputs = if (parsed is JsonArray) parsed.jsonArray.map { it.jsonObject } else listOf(parsed.jsonObject)
                val created = inputs.map { input ->
                    val n = seq++
                    buildJsonObject {
                        put("id", "srv-ing-$n")
                        put("recipe_id", input["recipe_id"] ?: JsonPrimitive(""))
                        put("name", input["name"] ?: JsonPrimitive(""))
                        put("amount", input["amount"] ?: JsonNull)
                        put("unit", input["unit"] ?: JsonNull)
                        put("category", input["category"] ?: JsonNull)
                        put("sort_order", input["sort_order"] ?: JsonPrimitive(0))
                    }
                }
                recipeIngredients.addAll(created)
                respondPostgrest(request, created, HttpStatusCode.Created)
            }

            HttpMethod.Delete -> {
                val recipeIdFilter = eqFilter(request, "recipe_id")
                recipeIngredients.removeAll { it["recipe_id"]?.jsonPrimitive?.contentOrNull == recipeIdFilter }
                respond("", HttpStatusCode.NoContent, jsonHeaders)
            }

            else -> respond("", HttpStatusCode.MethodNotAllowed, jsonHeaders)
        }

    private fun MockRequestHandleScope.respondPostgrest(
        request: HttpRequestData,
        rows: List<JsonObject>,
        status: HttpStatusCode,
    ): HttpResponseData {
        val wantsSingleObject = request.headers[HttpHeaders.Accept]
            ?.contains("vnd.pgrst.object+json", ignoreCase = true) == true
        val payload = if (wantsSingleObject && rows.isNotEmpty()) {
            rows.first().toString()
        } else {
            buildJsonArray { rows.forEach { add(it) } }.toString()
        }
        return respond(payload, status, jsonHeaders)
    }

    private fun readBodyJson(request: HttpRequestData): JsonElement {
        val raw = when (val body = request.body) {
            is TextContent -> body.text
            is ByteArrayContent -> body.bytes().decodeToString()
            else -> ""
        }
        return if (raw.isBlank()) buildJsonObject {} else json.parseToJsonElement(raw)
    }

    private fun eqFilter(request: HttpRequestData, param: String): String? =
        request.url.parameters[param]?.removePrefix("eq.")

    private fun timestamp(n: Int): String {
        val secs = (n % 59).toString().padStart(2, '0')
        val mins = (n / 59).toString().padStart(2, '0')
        return "2026-12-16T12:$mins:${secs}Z"
    }
}
