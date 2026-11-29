# R8 混淆/收缩规则（release）。
# 原则：业务代码全量参与收缩；只有「反射触达」的第三方边界显式 keep。
# 历史教训：此前开启混淆时未保留弹幕引擎的反射构造器，运行时闪退。

# ===== danmaku-engine（akdanmaku，反射 ECS）=====
# EngineExt.createSystem 用 getConstructor(DanmakuContext).newInstance 反射创建 System；
# ashley PooledEngine 反射实例化 Component；两者都无法被 R8 静态追踪，整包保留。
-keep class com.kuaishou.akdanmaku.** { *; }
-keep class com.badlogic.gdx.ashley.** { *; }

# ===== androidsvg =====
# SVGParser 内部按元素名反射/字符串查找处理器路径，保守整包保留（体积小）。
-keep class com.caverock.androidsvg.** { *; }

# ===== kotlinx.serialization =====
# 序列化器由编译插件生成并静态引用，官方 consumer rules 已随包提供；
# 这里只兜底 @Serializable 类的 companion serializer 查找路径。
-keepclassmembers @kotlinx.serialization.Serializable class * {
    *** Companion;
}
# Navigation-Compose type-safe 路由：参数反序列化按 serialName（= 全限定类名字符串）
# 反查 KClass，R8 改名后直接抛「Cannot find class with name」并启动即崩
# （实测 UserCollectionKind 路由枚举崩溃）。@Serializable 类一律保留原名。
-keep @kotlinx.serialization.Serializable class dev.frost819.** { *; }

# ===== OkHttp / Ktor / Coil / media3 / Compose / Room / Hilt =====
# 均自带 consumer rules，无需额外配置。
# ktor-util 的 IDEA 调试探测引用了 JVM 专有的 java.lang.management（Android 无此类）。
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
