package com.movtery.zalithlauncher.feature.download.platform.curseforge

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.movtery.zalithlauncher.feature.download.Filters
import com.movtery.zalithlauncher.feature.download.InfoCache
import com.movtery.zalithlauncher.feature.download.enums.Category
import com.movtery.zalithlauncher.feature.download.enums.Classify
import com.movtery.zalithlauncher.feature.download.enums.Platform
import com.movtery.zalithlauncher.feature.download.item.InfoItem
import com.movtery.zalithlauncher.feature.download.item.ScreenshotItem
import com.movtery.zalithlauncher.feature.download.item.SearchResult
import com.movtery.zalithlauncher.feature.download.item.VersionItem
import com.movtery.zalithlauncher.feature.download.platform.PlatformNotSupportedException
import com.movtery.zalithlauncher.feature.download.utils.CategoryUtils
import com.movtery.zalithlauncher.feature.download.utils.PlatformUtils.Companion.safeRun
import com.movtery.zalithlauncher.feature.download.utils.VersionTypeUtils
import com.movtery.zalithlauncher.feature.log.Logging
import com.movtery.zalithlauncher.utils.MCVersionRegex.Companion.RELEASE_REGEX
import com.movtery.zalithlauncher.utils.ZHTools
import com.movtery.zalithlauncher.utils.stringutils.StringUtilsKt
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.modloaders.modpacks.api.ApiHandler
import net.kdt.pojavlaunch.utils.GsonJsonUtils
import java.io.IOException
import java.util.TreeSet
import java.util.function.Consumer

class CurseForgeCommonUtils {
    companion object {
        private const val ALGO_SHA_1 = 1
        private const val CURSEFORGE_MINECRAFT_GAME_ID = 432
        private const val CURSEFORGE_SEARCH_COUNT = 20
        private const val CURSEFORGE_PAGINATION_SIZE = 50
        private const val MAX_RESULTS = 10_000
        internal const val CURSEFORGE_MODPACK_CLASS_ID = 4471
        internal const val CURSEFORGE_MOD_CLASS_ID = 6

        internal fun putDefaultParams(params: HashMap<String, Any>, filters: Filters, index: Int) {
            params["gameId"] = CURSEFORGE_MINECRAFT_GAME_ID
            params["searchFilter"] = filters.name
            params["sortField"] = filters.sort.curseforge
            params["sortOrder"] = "desc"
            params["pageSize"] = CURSEFORGE_SEARCH_COUNT
            filters.category.curseforgeID?.let { if (filters.category != Category.ALL) params["categoryId"] = it }
            filters.mcVersion?.let { if (it.isNotEmpty()) params["gameVersion"] = it }
            params["index"] = index
        }

        internal fun getAllCategories(hit: JsonObject): Set<Category> {
            val list: MutableSet<Category> = TreeSet()
            for (categories in hit["categories"].asJsonArray) {
                val id = categories.asJsonObject["id"].asString
                CategoryUtils.getCategoryByCurseForge(id)?.let { list.add(it) }
            }
            return list
        }

        internal fun getIconUrl(hit: JsonObject): String? {
            return runCatching {
                hit.getAsJsonObject("logo").get("thumbnailUrl").asString
            }.getOrNull()
        }

        internal fun getScreenshots(api: ApiHandler, projectId: String): List<ScreenshotItem> {
            searchModFromID(api, projectId)?.let { jsonObject ->
                val hit = jsonObject.getAsJsonObject("data")
                val screenshotItems: MutableList<ScreenshotItem> = ArrayList()
                hit.getAsJsonArray("screenshots").forEach { element ->
                    val screenshotObject = element.asJsonObject
                    screenshotItems.add(
                        ScreenshotItem(
                            screenshotObject.get("url").asString,
                            StringUtilsKt.getNonEmptyOrBlank(screenshotObject.get("title").asString),
                            StringUtilsKt.getNonEmptyOrBlank(screenshotObject.get("description").asString),
                        )
                    )
                }
                return screenshotItems
            }
            return emptyList()
        }

        internal fun getResults(api: ApiHandler, lastResult: SearchResult, filters: Filters, classId: Int, classify: Classify): SearchResult? {
            if (filters.category != Category.ALL && filters.category.curseforgeID == null) {
                throw PlatformNotSupportedException("The platform does not support the ${filters.category} category!")
            }

            val params = HashMap<String, Any>()
            putDefaultParams(params, filters, lastResult.previousCount)
            params["classId"] = classId

            val response = api.get("mods/search", params, JsonObject::class.java) ?: return null
            val dataArray = response.getAsJsonArray("data") ?: return null

            val infoItems: MutableList<InfoItem> = ArrayList()
            for (data in dataArray) {
                val dataElement = data.asJsonObject
                getInfoItem(dataElement, classify)?.let { item ->
                    infoItems.add(item)
                }
            }

            return returnResults(lastResult, infoItems, dataArray, response)
        }

        internal fun getInfoItem(dataObject: JsonObject, classify: Classify): InfoItem? {
            return InfoItem(
                classify,
                Platform.CURSEFORGE,
                dataObject.get("id").asString,
                dataObject.get("slug").asString,
                getAuthors(dataObject.get("authors").asJsonArray).toTypedArray(),
                dataObject.get("name").asString,
                dataObject.get("summary").asString + if (distributionAllowed(dataObject)) "" else
                    "\n" + com.movtery.zalithlauncher.context.ContextExecutor.getString(com.movtery.zalithlauncher.R.string.cf_restricted_project),
                dataObject.get("downloadCount").asLong,
                ZHTools.getDate(dataObject.get("dateCreated").asString),
                getIconUrl(dataObject),
                getAllCategories(dataObject).toList(),
            )
        }

        @Throws(Throwable::class)
        internal fun getVersions(api: ApiHandler, infoItem: InfoItem, force: Boolean): List<VersionItem>? {
            if (!force && InfoCache.VersionCache.containsKey(infoItem.projectId)) return InfoCache.VersionCache.get(infoItem.projectId)

            val allData = getPaginatedData(api, infoItem.projectId)

            val versionsItem: MutableList<VersionItem> = ArrayList()
            for (data in allData) {
                try {
                    //获取版本信息
                    val mcVersions: MutableSet<String> = TreeSet()
                    for (gameVersionElement in data.getAsJsonArray("gameVersions")) {
                        val gameVersion = gameVersionElement.asString
                        mcVersions.add(gameVersion)
                    }
                    //过滤非MC版本的元素
                    val releaseRegex = RELEASE_REGEX
                    val nonMCVersion: MutableSet<String> = TreeSet()
                    mcVersions.forEach(Consumer { string: String ->
                        if (!releaseRegex.matcher(string).find()) nonMCVersion.add(string)
                    })
                    if (nonMCVersion.isNotEmpty()) mcVersions.removeAll(nonMCVersion)

                    versionsItem.add(
                        VersionItem(
                            infoItem.projectId,
                            data.get("displayName").asString,
                            data.get("downloadCount").asLong,
                            ZHTools.getDate(data.get("fileDate").asString),
                            mcVersions.toList(),
                            VersionTypeUtils.getVersionType(data.get("releaseType").asString),
                            data.get("fileName").asString,
                            getSha1FromData(data),
                            permittedDownloadUrl(data) ?: continue
                        )
                    )
                } catch (e: Exception) {
                    Logging.e("CurseForgeHelper", Tools.printToString(e))
                    continue
                }
            }

            InfoCache.VersionCache.put(infoItem.projectId, versionsItem)
            return versionsItem
        }

        internal fun getAuthors(array: JsonArray): List<String> {
            val authors: MutableList<String> = ArrayList()
            for (authorElement in array) {
                val authorObject = authorElement.asJsonObject
                authors.add(authorObject.get("name").asString)
            }
            return authors
        }

        internal fun getSha1FromData(jsonObject: JsonObject): String? {
            val hashes = GsonJsonUtils.getJsonArraySafe(jsonObject, "hashes") ?: return null
            for (jsonElement in hashes) {
                // The sha1 = 1; md5 = 2;
                val jsonObject1 = GsonJsonUtils.getJsonObjectSafe(jsonElement)
                if (GsonJsonUtils.getIntSafe(jsonObject1, "algo", -1) == ALGO_SHA_1) {
                    return GsonJsonUtils.getStringSafe(jsonObject1, "value")
                }
            }
            return null
        }

        internal fun distributionAllowed(project: JsonObject): Boolean =
            project.get("allowModDistribution")?.takeUnless { it.isJsonNull }?.asBoolean != false

        internal fun permittedDownloadUrl(file: JsonObject): String? {
            if (file.get("isAvailable")?.takeUnless { it.isJsonNull }?.asBoolean != true) return null
            val url = file.get("downloadUrl")?.takeUnless { it.isJsonNull }?.asString ?: return null
            return runCatching {
                val uri = java.net.URI(url)
                val host = uri.host?.lowercase() ?: return null
                if (uri.scheme != "https" || uri.userInfo != null ||
                    !(host == "forgecdn.net" || host.endsWith(".forgecdn.net") ||
                      host == "curseforge.com" || host.endsWith(".curseforge.com"))) return null
                url
            }.getOrNull()
        }

        internal fun getDownloadUrl(api: ApiHandler, projectID: Long, fileID: Long): String? {
            val project = api.get("mods/$projectID", JsonObject::class.java)?.getAsJsonObject("data") ?: return null
            if (!distributionAllowed(project)) return null
            val file = api.get("mods/$projectID/files/$fileID", JsonObject::class.java)?.getAsJsonObject("data") ?: return null
            // Do not synthesize CDN links for files whose author/API denies distribution.
            return permittedDownloadUrl(file)
        }

        internal fun getDownloadSha1(api: ApiHandler, projectID: Long, fileID: Long): String? {
            // Try the api endpoint, die in the other case
            val response = api.safeRun { get("mods/$projectID/files/$fileID", JsonObject::class.java) }
            val data = GsonJsonUtils.getJsonObjectSafe(response, "data") ?: return null
            return getSha1FromData(data)
        }

        internal fun searchModFromID(api: ApiHandler, id: String): JsonObject? {
            return try { api.get("mods/$id", JsonObject::class.java) }
            catch (e: CurseForgeApi.ApiException) {
                if (e.failure == CurseForgeApi.Failure.NOT_FOUND) null else throw e
            }
        }

        @Throws(IOException::class)
        internal fun getPaginatedData(api: ApiHandler, projectId: String): List<JsonObject> {
            val dataList: MutableList<JsonObject> = ArrayList()
            val project = api.get("mods/$projectId", JsonObject::class.java)?.getAsJsonObject("data")
                ?: throw IOException("CurseForge project is unavailable")
            if (!distributionAllowed(project)) throw CurseForgeApi.ApiException(CurseForgeApi.Failure.NOT_FOUND)
            var index = 0
            while (index >= 0 && index < MAX_RESULTS) {
                val params = HashMap<String, Any>()
                params["index"] = index
                params["pageSize"] = CURSEFORGE_PAGINATION_SIZE

                val response = api.get("mods/$projectId/files", params, JsonObject::class.java)
                val data = GsonJsonUtils.getJsonArraySafe(response, "data") ?: throw IOException("Invalid data!")

                for (i in 0 until data.size()) {
                    val fileInfo = data[i].asJsonObject
                    if (fileInfo["isServerPack"]?.takeUnless { it.isJsonNull }?.asBoolean == true) continue
                    if (permittedDownloadUrl(fileInfo) == null) continue
                    dataList.add(fileInfo)
                }
                if (data.size() < CURSEFORGE_PAGINATION_SIZE) {
                    index = -1
                    continue
                }
                index += CURSEFORGE_PAGINATION_SIZE
            }

            if (dataList.isEmpty()) throw CurseForgeApi.ApiException(CurseForgeApi.Failure.NOT_FOUND)
            return dataList
        }

        internal fun returnResults(
            lastResult: SearchResult,
            infoItems: List<InfoItem>,
            dataArray: JsonArray,
            response: JsonObject
        ): SearchResult = lastResult.apply {
            this.infoItems.addAll(infoItems)
            this.previousCount += dataArray.size()
            this.totalResultCount = response.getAsJsonObject("pagination").get("totalCount").asInt
            this.isLastPage = dataArray.size() < CURSEFORGE_SEARCH_COUNT || this.previousCount >= minOf(totalResultCount, MAX_RESULTS)
        }
    }
}