package pl.thelpy.wear

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The merged manifest of the variant under test: the `thelpy.wear.application` convention passes its path as the
 * system property `thelpy.mergedManifest` (MergedManifestTest, ReleaseManifestTest).
 */
internal object MergedManifestXml {
    private const val PROPERTY = "thelpy.mergedManifest"
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    /** Component tags that can be exported. */
    val COMPONENT_TAGS: List<String> = listOf("activity", "activity-alias", "service", "receiver", "provider")

    fun load(): Element {
        val path = System.getProperty(PROPERTY)
        require(!path.isNullOrBlank()) { "$PROPERTY is not set (see WearApplicationConventionPlugin)" }
        return DocumentBuilderFactory
            .newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(File(path))
            .documentElement
    }

    fun Element.android(attribute: String): String = getAttributeNS(ANDROID_NS, attribute)

    fun Element.children(tag: String): List<Element> =
        (0 until childNodes.length)
            .map { childNodes.item(it) }
            .filterIsInstance<Element>()
            .filter { it.tagName == tag }
}
