package ch.difty.scipamato.common.web.config

import com.giffing.wicket.spring.boot.starter.configuration.extensions.external.development.springboot.devtools.SpringDevToolsSerializer
import org.apache.wicket.serialize.ISerializer
import org.apache.wicket.settings.FrameworkSettings
import org.springframework.core.ConfigurableObjectInputStream
import org.springframework.core.serializer.support.DeserializingConverter
import org.springframework.core.serializer.support.SerializingConverter
import org.springframework.util.ClassUtils
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.Modifier

/**
 * Replaces the [SpringDevToolsSerializer] of wicket-spring-boot-starter (#200).
 *
 * Both resolve classes with the context class loader at construction time, so pages
 * can be deserialized after a Spring Boot DevTools restart. The starter uses Spring's
 * [ConfigurableObjectInputStream], which defines every proxy class in that loader.
 * This fails for proxies with a non-public interface defined in another loader, e.g.
 * Spring's `SerializableTypeWrapper.SerializableTypeProxy` used for serialized type
 * variables of `@SpringBean` fields: "non-public interface is not defined by the given loader".
 *
 * Like [java.io.ObjectInputStream], this serializer defines such a proxy class in the
 * loader of the non-public interface.
 */
class DevToolsSerializer(
    private val classLoader: ClassLoader? = Thread.currentThread().contextClassLoader,
) : ISerializer {

    private val serializer = SerializingConverter()
    private val deserializer = DeserializingConverter { input -> readObject(input) }

    override fun serialize(obj: Any): ByteArray = serializer.convert(obj)

    override fun deserialize(data: ByteArray): Any = deserializer.convert(data)

    private fun readObject(input: InputStream): Any = try {
        ProxyAwareObjectInputStream(input, classLoader).readObject()
    } catch (ex: ClassNotFoundException) {
        throw IOException("Failed to deserialize object type", ex)
    }

    private class ProxyAwareObjectInputStream(input: InputStream, private val loader: ClassLoader?) :
        ConfigurableObjectInputStream(input, loader) {

        override fun resolveProxyClass(interfaces: Array<String>): Class<*> {
            val resolved = interfaces.map { ClassUtils.forName(it, loader) }
            val nonPublicLoaders = resolved
                .filterNot { Modifier.isPublic(it.modifiers) }
                .map { it.classLoader }
                .distinct()
            return when (nonPublicLoaders.size) {
                0 -> super.resolveProxyClass(interfaces)
                1 -> try {
                    ClassUtils.createCompositeInterface(resolved.toTypedArray(), nonPublicLoaders.single())
                } catch (ex: IllegalArgumentException) {
                    throw ClassNotFoundException("Cannot create proxy class for ${interfaces.toList()}", ex)
                }
                else -> throw IllegalAccessError("Conflicting non-public interface class loaders for ${interfaces.toList()}")
            }
        }
    }
}

/**
 * Replaces the [SpringDevToolsSerializer] with the [DevToolsSerializer], if present.
 * Without DevTools (e.g. in production) the serializer is left untouched.
 * Call after the wicket-spring-boot-starter initialized the application.
 */
fun FrameworkSettings.fixDevToolsSerializer() {
    if (serializer is SpringDevToolsSerializer) serializer = DevToolsSerializer()
}
