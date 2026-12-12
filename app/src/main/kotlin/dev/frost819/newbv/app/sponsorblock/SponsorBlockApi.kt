package dev.frost819.newbv.app.sponsorblock

import dev.frost819.newbv.core.log.Loggers
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** v4 协议分片哈希前缀长度：sha256(bvid) 十六进制前 [SPONSOR_HASH_PREFIX_LENGTH] 位。 */
internal const val SPONSOR_HASH_PREFIX_LENGTH = 4

/** v4 协议响应用 JSON（容忍未知字段）。 */
internal val sponsorBlockJson = Json { ignoreUnknownKeys = true }

/**
 * v4 协议分片哈希：`sha256(bvid)` 十六进制前 4 位（与浏览器插件
 * [BilibiliSponsorBlock/plugin] 的 `getVideoIDHash(...).slice(0, 4)` 一致）。
 *
 * @param bvid 视频 BV 号（大小写敏感，须为详情接口返回的规范形式）
 */
internal fun sponsorHashPrefix(bvid: String): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(bvid.toByteArray(Charsets.UTF_8))
        .joinToString(separator = "") { byte -> "%02x".format(byte) }
        .take(SPONSOR_HASH_PREFIX_LENGTH)

/**
 * 解析 v4 分片桶响应：匹配 [bvid] 对应的桶，仅保留 `actionType` 为 skip 的片段。
 *
 * `mute`（静音）/`full`（整片标注）/`poi`（高亮）不是"跳过片段"，忽略；
 * 缺 `actionType` 的旧式条目按 skip 处理；残缺条目（时间非递增）丢弃。
 *
 * @param jsonText 接口原文（`[{ videoID, segments: [...] }]`）
 * @param bvid 目标视频 BV 号
 * @return 按服务端顺序的片段列表；解析失败或没有该视频时为空列表
 */
internal fun parseSponsorBuckets(
    jsonText: String,
    bvid: String,
    json: Json = sponsorBlockJson,
): List<SponsorSegment> {
    val buckets =
        runCatching { json.decodeFromString<List<SponsorSegmentBucket>>(jsonText) }
            .getOrNull()
            .orEmpty()
    val bucket = buckets.firstOrNull { it.videoId.equals(bvid, ignoreCase = true) } ?: return emptyList()
    return bucket.segments.mapNotNull { entry ->
        if (entry.actionType != null && entry.actionType != "skip") return@mapNotNull null
        if (entry.segment.size < 2) return@mapNotNull null
        val startMs = (entry.segment[0] * 1000).toLong()
        val endMs = (entry.segment[1] * 1000).toLong()
        if (endMs <= startMs) return@mapNotNull null
        SponsorSegment(
            // 个别镜像可能缺 UUID：用分类 + 区间构造稳定 id，避免多条片段共用空 id 被去重
            id = entry.uuid.ifEmpty { "${entry.category}_${startMs}_$endMs" },
            category = entry.category,
            startMs = startMs,
            endMs = endMs,
        )
    }
}

/** v4 服务清单响应（server_list / servers.v4.json）。 */
@Serializable
internal data class SponsorServerListResponse(
    val servers: List<SponsorServerEntry> = emptyList(),
)

/** 服务清单中的单条节点（[role] 为 primary/mirror/alias）。 */
@Serializable
internal data class SponsorServerEntry(
    val url: String = "",
    val role: String = "mirror",
)

/** v4 分片桶：同一哈希前缀下按视频聚合的片段。 */
@Serializable
internal data class SponsorSegmentBucket(
    @SerialName("videoID") val videoId: String = "",
    val segments: List<SponsorSegmentEntry> = emptyList(),
)

/** v4 片段条目（`segment` 为起止秒）。 */
@Serializable
internal data class SponsorSegmentEntry(
    @SerialName("UUID") val uuid: String = "",
    val category: String = "",
    val actionType: String? = null,
    val segment: List<Double> = emptyList(),
)

/**
 * BilibiliSponsorBlock 社区服务器 API（v4 协议）。
 *
 * 2026-12 起原 `bsbsb.top/api/skipSegments?videoID=` v1 接口下线（404），
 * 社区整体迁移到 [BilibiliSponsorBlock/server]：
 *
 * - 节点清单由官方 server list 下发（schemaVersion 4，`servers[].url`，
 *   primary 优先、mirror 兜底）：缓存过期时后台刷新、不阻塞查询，
 *   首次查询用内置 primary 兜底，清单不可达也不影响跳过。
 * - 片段接口 `GET {node}/api/skipSegments/{sha256(bvid) 前 4 位}`，
 *   响应 `[{ videoID, segments: [{ UUID, category, actionType, segment: [start, end] }] }]`，
 *   客户端按 videoID 匹配并按 actionType 过滤。
 *
 * 节点清单进程内缓存 24 小时；单次查询有总预算（[TOTAL_BUDGET_MS]），
 * 任何失败均返回空列表，绝不影响正常播放。
 *
 * 参考实现：[BilibiliSponsorBlock/plugin]（浏览器扩展，BiliFlashDrop）。
 *
 * [BilibiliSponsorBlock/server]: https://github.com/BilibiliSponsorBlock/server
 * [BilibiliSponsorBlock/plugin]: https://github.com/BilibiliSponsorBlock/plugin
 */
@Singleton
class SponsorBlockApi
    @Inject
    constructor() {
        private val logger = Loggers.get("SponsorBlockApi")

        private val client =
            HttpClient(OkHttp) {
                expectSuccess = false
                install(HttpTimeout) {
                    requestTimeoutMillis = DEFAULT_TIMEOUT_MS
                    connectTimeoutMillis = DEFAULT_TIMEOUT_MS
                    socketTimeoutMillis = DEFAULT_TIMEOUT_MS
                }
            }

        /** 后台刷新清单用的应用级作用域（@Singleton，随进程存活）。 */
        private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** 节点清单缓存（@Volatile 保证跨线程可见性）。 */
        @Volatile private var cachedNodes: List<String>? = null
        @Volatile private var cachedNodesAtMs: Long = 0L

        /** 上次清单刷新尝试时间（失败也记，按 [REFRESH_RETRY_MS] 节流重试）。 */
        @Volatile private var lastRefreshAtMs: Long = 0L

        /** 清单刷新互斥标记，避免并发重复拉取。 */
        private val refreshing = AtomicBoolean(false)

        /**
         * 获取视频的社区片段。
         *
         * 依次尝试节点清单中的节点（primary 在前），首个有权威结果即返回：
         * 200 → 解析后返回（可为空）；404 → 该哈希桶确实没有片段，返回空。
         * 网络错误 / 非 2xx 状态视为节点不可用，换下一个节点。
         *
         * @param bvid 视频 BV 号
         * @return 片段列表；网络失败、超时或无片段时为空列表
         */
        suspend fun getSegments(bvid: String): List<SponsorSegment> {
            if (bvid.isEmpty()) return emptyList()
            val deadline = System.currentTimeMillis() + TOTAL_BUDGET_MS
            val hashPrefix = sponsorHashPrefix(bvid)
            for (node in availableNodes().take(MAX_NODE_ATTEMPTS)) {
                val remainingMs = deadline - System.currentTimeMillis()
                if (remainingMs < MIN_REQUEST_MS) break
                val result = fetchSegmentsFromNode(node, hashPrefix, bvid, remainingMs.coerceAtMost(NODE_TIMEOUT_MS))
                if (result != null) return result
            }
            return emptyList()
        }

        /**
         * 从单个节点拉取分片桶。
         *
         * @return 权威结果（可为空列表）；节点不可用（网络错误、非 2xx/404）返回 null
         */
        private suspend fun fetchSegmentsFromNode(
            node: String,
            hashPrefix: String,
            bvid: String,
            timeoutMs: Long,
        ): List<SponsorSegment>? =
            runCatching {
                val response =
                    client.get("$node/api/skipSegments/$hashPrefix") {
                        timeout {
                            requestTimeoutMillis = timeoutMs
                            connectTimeoutMillis = timeoutMs
                            socketTimeoutMillis = timeoutMs
                        }
                    }
                when {
                    response.status == HttpStatusCode.NotFound -> emptyList()
                    response.status.isSuccess() -> parseSponsorBuckets(response.bodyAsText(), bvid)
                    else -> null
                }
            }.onFailure { error ->
                logger.warn { "SponsorBlock node $node failed: ${error.message}" }
            }.getOrNull()

        /**
         * 当前可用节点：缓存未过期直接返回；过期/未缓存时触发后台刷新。
         *
         * 刷新不阻塞本次查询（播放优先）：首次查询用内置 primary 兜底，
         * 刷新成功后后续查询改用官方清单（新的 primary/mirror）。
         */
        private fun availableNodes(): List<String> {
            val now = System.currentTimeMillis()
            val cached = cachedNodes
            val expired = cached == null || now - cachedNodesAtMs >= NODE_CACHE_TTL_MS
            if (expired && now - lastRefreshAtMs >= REFRESH_RETRY_MS) {
                lastRefreshAtMs = now
                refreshNodesAsync()
            }
            return cached ?: FALLBACK_NODES
        }

        /** 后台刷新节点清单（失败按 [REFRESH_RETRY_MS] 节流重试，不占查询预算）。 */
        private fun refreshNodesAsync() {
            if (!refreshing.compareAndSet(false, true)) return
            refreshScope.launch {
                try {
                    val nodes = fetchServerList(LIST_TIMEOUT_MS)
                    if (nodes.isNotEmpty()) {
                        cachedNodes = nodes
                        cachedNodesAtMs = System.currentTimeMillis()
                    }
                } finally {
                    refreshing.set(false)
                }
            }
        }

        /**
         * 依次尝试官方清单来源（GitHub 原始文件、nkbe.top 镜像）。
         *
         * @return 可用的节点地址列表（primary 优先）；全部失败时为空列表
         */
        private suspend fun fetchServerList(timeoutMs: Long): List<String> {
            for (url in SERVER_LIST_URLS) {
                val nodes =
                    runCatching {
                        val response =
                            client.get(url) {
                                timeout {
                                    requestTimeoutMillis = timeoutMs
                                    connectTimeoutMillis = timeoutMs
                                    socketTimeoutMillis = timeoutMs
                                }
                            }
                        if (!response.status.isSuccess()) return@runCatching emptyList()
                        parseServerList(response.bodyAsText())
                    }.onFailure { error ->
                        logger.warn { "SponsorBlock server list $url failed: ${error.message}" }
                    }.getOrDefault(emptyList())
                if (nodes.isNotEmpty()) return nodes
            }
            return emptyList()
        }

        /** 解析 v4 服务清单：仅取 https 节点，primary 排在前面，保持清单内相对顺序。 */
        private fun parseServerList(jsonText: String): List<String> =
            runCatching { sponsorBlockJson.decodeFromString<SponsorServerListResponse>(jsonText) }
                .getOrNull()
                ?.servers
                .orEmpty()
                .filter { it.url.startsWith("https://") }
                .sortedBy { entry -> if (entry.role == "primary") 0 else 1 }
                .map { entry -> entry.url.trim().trimEnd('/') }
                .filter { it.isNotEmpty() }
                .distinct()

        private companion object {
            /** HttpTimeout 插件的默认超时（单请求会按剩余预算覆盖）。 */
            const val DEFAULT_TIMEOUT_MS = 6_000L

            /** 单次查询总预算：留在 PlayerViewModel 的 10s 外层超时以内。 */
            const val TOTAL_BUDGET_MS = 8_500L

            /** 单个节点/清单请求的超时。 */
            const val NODE_TIMEOUT_MS = 3_500L
            const val LIST_TIMEOUT_MS = 4_000L

            /** 剩余预算低于该值不再尝试下一个节点。 */
            const val MIN_REQUEST_MS = 1_000L

            /** 节点清单缓存时长。 */
            const val NODE_CACHE_TTL_MS = 24 * 60 * 60 * 1000L

            /** 清单刷新失败后的重试间隔（避免每个视频都重试拉取）。 */
            const val REFRESH_RETRY_MS = 15 * 60 * 1000L

            /** 最多尝试的节点数（primary + 一个兜底镜像）。 */
            const val MAX_NODE_ATTEMPTS = 2

            /** 官方节点清单：GitHub 原始文件（规范源）与 nkbe.top 镜像（同 schemaVersion 4）。 */
            val SERVER_LIST_URLS =
                listOf(
                    "https://raw.githubusercontent.com/BilibiliSponsorBlock/server_list/main/data/servers.json",
                    "https://www.nkbe.top/bilisponsorblock/servers.v4.json",
                )

            /** 清单不可用时的内置兜底节点（官方 primary，2026-12 快照）。 */
            val FALLBACK_NODES =
                listOf(
                    "https://bsb.prts.cc",
                    "https://bsb.mugendaimewtype.com",
                )
        }
    }
