import java.net.URI
import java.util.Properties
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.baselineprofile)
}

/**
 * The brand this build is (AATD-72): `-PastridBrand=<name>` reads `brands/<name>/brand.properties`
 * (keys as the `-P` properties below) and layers `brands/<name>/res` over the app's own resources. A
 * `-P` property beats the file; with neither, every value is hosted Astrid's and the build is
 * exactly what it was. See brands/README.md.
 */
val brandName: String? = providers.gradleProperty("astridBrand").orNull?.trim()?.takeIf { it.isNotEmpty() }
val brandDir: File? = brandName?.let { name ->
    rootProject.file("brands/$name").also { require(it.isDirectory) { "astridBrand=$name: no brands/$name directory" } }
}
val brandProfile = Properties().apply {
    brandDir?.resolve("brand.properties")?.takeIf { it.isFile }?.reader()?.use(::load)
}

/** A brand value: the Gradle property, else the brand's profile, else [default]; blank counts as unset. */
fun brand(property: String, default: String): String =
    (providers.gradleProperty(property).orNull ?: brandProfile.getProperty(property))?.trim()?.takeIf { it.isNotEmpty() } ?: default

val brandBaseUrl = brand("astridBaseUrl", "https://astrid.cc").trimEnd('/')
val brandUrlScheme = brand("astridUrlScheme", "astrid").lowercase().also {
    require(Regex("[a-z][a-z0-9+.-]*").matches(it)) { "astridUrlScheme=$it is not a URL scheme" }
}
val brandBaseHost: String = URI(brandBaseUrl).host ?: error("astridBaseUrl=$brandBaseUrl has no host")

/**
 * The https hosts whose links open the app: `astridLinkHosts` (comma-separated), else the server's
 * host and, for an apex domain, its `www.` twin — astrid.cc and www.astrid.cc for hosted Astrid.
 * The manifest has room for two.
 */
val brandLinkHosts: List<String> = brand("astridLinkHosts", "").split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    .ifEmpty { listOf(brandBaseHost) + if (brandBaseHost.count { it == '.' } == 1) listOf("www.$brandBaseHost") else emptyList() }
    .let { (listOf(brandBaseHost) + it).distinct() }
    .also { require(it.size <= 2) { "astridLinkHosts: at most two hosts, the server's own included (got $it)" } }

/**
 * Whether Android verifies those hosts (AATD-76): only true once every host serves
 * `/.well-known/assetlinks.json` naming this package and its signing key (brands/README.md).
 * Astrid's site does not yet, so Astrid's is false and its links still offer a chooser.
 */
val brandLinkAutoVerify: Boolean = brand("astridLinkAutoVerify", "false").lowercase().let {
    require(it == "true" || it == "false") { "astridLinkAutoVerify=$it: true or false" }
    it == "true"
}

/**
 * The Firebase project push comes through (ADEV-865), under the resource names Firebase starts itself
 * from: what its google-services plugin would write from google-services.json. These name the app and
 * ship in every APK; the key that may send is the server's alone. A partner's package needs its own
 * project: with none, Firebase never starts and that build has no push.
 */
val hostedApplicationId = "com.gracefultools.astrid"
val brandApplicationId = brand("astridApplicationId", hostedApplicationId)
val brandFirebase: Map<String, String> = listOf(
    Triple("project_id", "astridFirebaseProjectId", "astrid-res"),
    Triple("gcm_defaultSenderId", "astridFirebaseSenderId", "195880614240"),
    Triple("google_app_id", "astridFirebaseAppId", "1:195880614240:android:dd7c5dfa0f00afcd774605"),
    Triple("google_api_key", "astridFirebaseApiKey", "AIzaSyD3mUgP0M8qiocdRwTHQNEIWf4vSryA8e4"),
).associate { (resource, property, hosted) ->
    resource to brand(property, if (brandApplicationId == hostedApplicationId) hosted else "")
}.filterValues { it.isNotEmpty() }.also {
    require(it.size == 0 || it.size == 4) { "astridFirebase*: set all four of ProjectId, SenderId, AppId and ApiKey, or none" }
}

android {
    namespace = "com.gracefultools.astrid"
    compileSdk = 37
    // The NDK scripts/build-core.sh builds the core with (~/dev-tools/android-env.sh, CI's android-setup).
    // Without it AGP cannot strip libastrid_uniffi.so and packages it as-is, symbol table and all
    // (~3.5 MB per ABI), and cannot extract the symbols Play needs to read a native crash (AATD-91).
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = brandApplicationId
        minSdk = 28
        targetSdk = 36
        // Per build (AATD-90): `-PastridVersionCode` from CI (or ORG_GRADLE_PROJECT_astridVersionCode),
        // or a brand's profile. Play needs a higher versionCode for every upload of each package.
        versionCode = brand("astridVersionCode", "1").let { code ->
            code.toIntOrNull()?.takeIf { it in 1..2_100_000_000 }
                ?: error("astridVersionCode=$code: a whole number from 1 to 2100000000 (Play's limit)")
        }
        versionName = brand("astridVersionName", "0.1.0")
        testInstrumentationRunner = "com.gracefultools.astrid.AstridTestRunner"

        // Exactly the ABIs scripts/build-core.sh builds the core for. JNA alone ships seven, and an
        // unfiltered package advertised them all, so Play would install it on a 32-bit phone where
        // libastrid_uniffi.so does not exist and the app dies at startup (AATD-88). Adding an ABI
        // means adding it to build-core.sh too; scripts/check-native-abis.sh holds the two together.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }

        // The brand's identity (iOS Brand.swift's Info.plist keys), set per build with Gradle
        // properties — `./gradlew assembleDebug -PastridBaseUrl=https://tasks.example.com`. Unset,
        // every value is hosted Astrid's, so the default build is unchanged (AATD-71).
        brandField("ASTRID_BASE_URL", brandBaseUrl)
        brandField("ASTRID_SUPPORT_EMAIL", brand("astridSupportEmail", "support@astrid.cc"))
        brandField("ASTRID_INBOUND_TASK_EMAIL", brand("astridInboundTaskEmail", "remindme@astrid.cc"))
        brandField("ASTRID_AGENT_EMAIL_DOMAIN", brand("astridAgentEmailDomain", "astrid.cc"))

        // The app's identity (AATD-72). The scheme must be the one the core accepts callbacks on and
        // the server delivers to (astrid-web BRAND.appUrlScheme); the hand-off client is the id the
        // server's DesktopClient registry knows this app by, the core's "android" when blank.
        brandField("ASTRID_URL_SCHEME", brandUrlScheme)
        brandField("ASTRID_LINK_HOSTS", brandLinkHosts.joinToString(","))
        brandField("ASTRID_HANDOFF_CLIENT_ID", brand("astridHandoffClientId", ""))

        // The in-app accent (AATD-75), iOS's three: BrandAccentColor, -HoverColor, -TextColor. Passed
        // raw; Brand checks each and falls back to Astrid's, so a typo is Astrid blue, not a crash.
        brandField("ASTRID_ACCENT_COLOR", brand("astridAccentColor", ""))
        brandField("ASTRID_ACCENT_HOVER_COLOR", brand("astridAccentHoverColor", ""))
        brandField("ASTRID_ACCENT_TEXT_COLOR", brand("astridAccentTextColor", ""))
        // The accent as text on a light and a dark card (tokens brand.accent-ink / -dark, AATD-90).
        // Blank: Astrid's tokens, or a partner's ink derived from its accent.
        brandField("ASTRID_ACCENT_INK_COLOR", brand("astridAccentInkColor", ""))
        brandField("ASTRID_ACCENT_INK_DARK_COLOR", brand("astridAccentInkDarkColor", ""))
        // The theme a fresh install starts on (web's NEXT_PUBLIC_BRAND_DEFAULT_THEME, AATD-90), and the
        // launch window behind it: each theme's page colour (AstridColors bgPrimary), so a Light brand
        // does not open on Ocean's cyan. Blank or unknown is Ocean, as Brand.defaultTheme reads it.
        val defaultTheme = brand("astridDefaultTheme", "").trim().lowercase()
        brandField("ASTRID_DEFAULT_THEME", defaultTheme)
        resValue("color", "launch_bg", when (defaultTheme) {
            "light", "auto" -> "#FFFFFFFF"
            "dark" -> "#FF111827"
            else -> "#FF88DCF8"
        })
        brandField("ASTRID_APP_NAME", brand("astridAppName", "Astrid"))   // Brand.appName, for code (AATD-90)
        resValue("string", "app_name", brand("astridAppName", "Astrid"))
        resValue("string", "brand_wordmark", brand("astridWordmark", "astrid"))
        brandFirebase.forEach { (name, value) -> resValue("string", name, value) }
        manifestPlaceholders += mapOf(
            "astridUrlScheme" to brandUrlScheme,
            "astridLinkHost" to brandLinkHosts.first(),
            "astridLinkHostAlt" to brandLinkHosts.last(),
            "astridLinkAutoVerify" to brandLinkAutoVerify.toString(),
        )
    }

    // The brand's icons and colours override the app's: build-type source sets outrank main, and
    // using them (not a product flavor) keeps every task name, so CI and predeploy are unchanged.
    brandDir?.resolve("res")?.takeIf { it.isDirectory }?.let { res ->
        sourceSets.getByName("debug").res.srcDir(res)
        sourceSets.getByName("release").res.srcDir(res)
    }

    // A real key comes from the environment (CI secrets, or keystore.properties kept out of git).
    // Without one, a release build is signed with the debug key so it can be installed and tested
    // — never uploaded (Play refuses a debug-signed bundle).
    signingConfigs {
        create("release") {
            val path = System.getenv("ASTRID_UPLOAD_KEYSTORE")
            if (path != null) {
                storeFile = file(path)
                storePassword = System.getenv("ASTRID_UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ASTRID_UPLOAD_KEY_ALIAS")
                keyPassword = System.getenv("ASTRID_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (System.getenv("ASTRID_UPLOAD_KEYSTORE") != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            // The core's symbol table goes into the bundle for Play's crash reports, and out of the
            // library that ships (AATD-91; core/Cargo.toml keeps it in the release build for this).
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true; resValues = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    lint {
        warningsAsErrors = false
        abortOnError = true
        checkDependencies = true
        // A string not yet translated falls back to English, on purpose, until AATD-23 covers it.
        warning += "MissingTranslation"
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

/** A `String` BuildConfig field holding [value]. */
fun com.android.build.api.dsl.DefaultConfig.brandField(field: String, value: String) {
    buildConfigField("String", field, "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
}

/**
 * The launcher shortcut (res/xml/shortcuts.xml) names the package and the scheme, and a resource
 * cannot take manifest placeholders, so it is generated from app/brand/shortcuts.xml (AATD-72).
 */
abstract class BrandShortcuts : DefaultTask() {
    @get:InputFile abstract val template: RegularFileProperty
    @get:Input abstract val applicationId: Property<String>
    @get:Input abstract val urlScheme: Property<String>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction fun write() {
        val xml = template.get().asFile.readText()
            .replace("@APPLICATION_ID@", applicationId.get())
            .replace("@URL_SCHEME@", urlScheme.get())
        outputDir.get().asFile.resolve("xml").apply { mkdirs() }.resolve("shortcuts.xml").writeText(xml)
    }
}

androidComponents {
    onVariants { variant ->
        val task = tasks.register<BrandShortcuts>("generate${variant.name.replaceFirstChar(Char::titlecase)}BrandShortcuts") {
            template.set(layout.projectDirectory.file("brand/shortcuts.xml"))
            applicationId.set(variant.applicationId)
            urlScheme.set(brandUrlScheme)
        }
        variant.sources.res?.addGeneratedSourceDirectory(task, BrandShortcuts::outputDir)
    }
}

/**
 * The network-security config (AATD-100). The core checks certificates through Android's trust
 * manager (rustls-platform-verifier), and that check's revocation fetches go over the app's own
 * networking, which this config governs.
 *
 * The verifier's AAR ships a config of its own that lets Android's revocation check fetch CRLs over
 * plain HTTP from the CA hosts that publish them. Without that, every certificate with no OCSP URL
 * (Let's Encrypt, Google Trust Services, and astrid.cc's own) reads as revoked. An app's config
 * replaces a library's, so this one is generated from the template, which adds user-installed roots,
 * plus the AAR's CRL hosts, at whatever version core/Cargo.lock pins. Nothing is copied by hand, so
 * nothing drifts.
 */
abstract class NetworkSecurityConfig : DefaultTask() {
    @get:InputFile abstract val template: RegularFileProperty
    @get:InputFiles abstract val verifierAar: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction fun write() {
        val aar = ZipFile(verifierAar.singleFile)
        val theirs = aar.use { zip ->
            zip.getInputStream(zip.getEntry("res/xml/network_security_config.xml")).bufferedReader().readText()
        }
        val crlHosts = Regex("""<domain-config\b.*?</domain-config>""", RegexOption.DOT_MATCHES_ALL).find(theirs)?.value
            ?: throw GradleException("AATD-100: the verifier's network_security_config.xml has no <domain-config> of CRL hosts")
        val xml = template.get().asFile.readText().replace("<!-- @VERIFIER_CRL_HOSTS@ -->", crlHosts)
        outputDir.get().asFile.resolve("xml").apply { mkdirs() }.resolve("network_security_config.xml").writeText(xml)
    }
}

@Suppress("UNCHECKED_CAST")
val rustlsPlatformVerifierVersion = rootProject.extra["rustlsPlatformVerifierVersion"] as Provider<String>
val rustlsPlatformVerifierAar = configurations.detachedConfiguration(
    dependencies.create("org.rustls:rustls-platform-verifier:${rustlsPlatformVerifierVersion.get()}@aar"),
).apply { isTransitive = false }

androidComponents {
    onVariants { variant ->
        val task = tasks.register<NetworkSecurityConfig>("generate${variant.name.replaceFirstChar(Char::titlecase)}NetworkSecurityConfig") {
            template.set(layout.projectDirectory.file("tls/network_security_config.xml"))
            verifierAar.from(rustlsPlatformVerifierAar)
        }
        variant.sources.res?.addGeneratedSourceDirectory(task, NetworkSecurityConfig::outputDir)
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":corebridge"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.work.runtime)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.coil.compose)
    // Coil 3 fetches http(s) images only with a network module (Coil 2 bundled OkHttp itself).
    implementation(libs.coil.network.okhttp)
    implementation(libs.play.review.ktx)
    implementation(libs.play.app.update.ktx)
    implementation(libs.firebase.messaging)
    // Google's own sign-in sheet (AATD-28): Credential Manager, its Play services provider, the ID token.
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)
    // Installs the committed baseline profile (src/release/generated/baselineProfiles) on devices
    // that did not get it from Play, so startup code is compiled ahead of time (AATD-93).
    implementation(libs.androidx.profileinstaller)
    "baselineProfile"(project(":baselineprofile"))
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    // JNA's desktop dispatch library, so a JVM test can call the real core through jna.library.path (AATD-105).
    testImplementation(libs.jna.jvm)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
}

/**
 * The Android runtimes Robolectric runs tests on (ADEV-1542). Left to itself it downloads them while
 * the tests run, outside Gradle's cache, locks and checksums, and one failed download fails dozens of
 * tests. One configuration per SDK: they are versions of one module, so sharing one would keep only
 * the newest. A test that needs another SDK adds it here and in gradle/libs.versions.toml.
 */
val robolectricRuntimes = mapOf(35 to libs.android.all.sdk35, 36 to libs.android.all.sdk36).map { (sdk, runtime) ->
    configurations.create("robolectricRuntimeSdk$sdk") {
        isCanBeConsumed = false
        isTransitive = false
    }.also { dependencies.add(it.name, runtime) }
}

/** Those jars in one folder under their Maven names, which is how Robolectric's offline mode finds them. */
val robolectricRuntimeJars = tasks.register<Sync>("robolectricRuntimeJars") {
    from(robolectricRuntimes)
    into(layout.buildDirectory.dir("robolectric-runtimes"))
}

tasks.withType<Test>().configureEach {
    systemProperty("jna.library.path", rootProject.file("corebridge/src/test/resources/native").absolutePath)
    // Robolectric's SDK 36 runtime sets FileDescriptor internals through SharedSecrets, which JDK 21
    // does not export; without this every Robolectric test fails in setup (AATD-92).
    jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
    // Offline, Robolectric reads its runtimes from this folder and never the network (ADEV-1542).
    inputs.files(robolectricRuntimeJars).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric-runtimes").get().asFile.absolutePath)
    // PlayListingTest reads the listing draft as files; an edit to it alone must re-run the tests.
    inputs.dir("src/main/play").withPathSensitivity(PathSensitivity.RELATIVE)
}

// Gradle says only that device tests failed and points at a report on the CI machine. Say which, and why.
val printDeviceTestFailures = tasks.register("printDeviceTestFailures") {
    val results = layout.buildDirectory.dir("outputs/androidTest-results/connected")
    doLast {
        val case = Regex("<testcase name=\"([^\"]*)\" classname=\"([^\"]*)\"[^>]*>\\s*<failure[^>]*>([\\s\\S]*?)</failure>")
        results.get().asFile.walkTopDown().filter { it.extension == "xml" }.forEach { file ->
            case.findAll(file.readText()).forEach { found ->
                val (name, type, why) = found.destructured
                println("DEVICE TEST FAILED $type.$name")
                why.lines().take(25).forEach { println("    $it") }
            }
        }
    }
}
tasks.matching { it.name == "connectedDebugAndroidTest" }.configureEach { finalizedBy(printDeviceTestFailures) }
