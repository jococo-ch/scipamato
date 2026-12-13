package ch.difty.scipamato.common.web.config

import com.giffing.wicket.spring.boot.starter.configuration.extensions.external.development.springboot.devtools.SpringDevToolsSerializer
import io.mockk.every
import io.mockk.mockk
import org.amshove.kluent.invoking
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldBeInstanceOf
import org.amshove.kluent.shouldThrow
import org.apache.wicket.Application
import org.apache.wicket.serialize.java.JavaSerializer
import org.apache.wicket.settings.FrameworkSettings
import org.junit.jupiter.api.Test
import org.springframework.core.ResolvableType
import org.springframework.core.serializer.support.SerializationFailedException
import java.io.Serializable
import java.lang.reflect.TypeVariable
import java.net.URL
import java.net.URLClassLoader

@Suppress("unused")
private class Holder<S : Serializable> {
    @JvmField
    var service: S? = null
}

internal class DevToolsSerializerTest {

    private val application = mockk<Application> { every { applicationKey } returns "test" }

    // Stands in for the class loader of a Spring Boot DevTools restart
    private val childLoader = URLClassLoader(arrayOf<URL>(), javaClass.classLoader)

    // Serialized as JDK proxy with the non-public SerializableTypeWrapper.SerializableTypeProxy
    private val typeVariableType = ResolvableType.forField(Holder::class.java.getDeclaredField("service"))

    @Test
    fun springDevToolsSerializer_failsWithTypeVariableProxy() {
        val data = SpringDevToolsSerializer().serialize(typeVariableType)
        val serializer = withContextClassLoader(childLoader) { SpringDevToolsSerializer() }
        invoking { serializer.deserialize(data) } shouldThrow SerializationFailedException::class
    }

    @Test
    fun deserializes_typeVariableProxy_withChildClassLoader() {
        val serializer = DevToolsSerializer(childLoader)
        val result = serializer.deserialize(serializer.serialize(typeVariableType))
        result shouldBeInstanceOf ResolvableType::class
        (result as ResolvableType).type shouldBeInstanceOf TypeVariable::class
        result.type.typeName shouldBeEqualTo "S"
    }

    @Test
    fun deserializes_plainObject() {
        val serializer = DevToolsSerializer(childLoader)
        serializer.deserialize(serializer.serialize(arrayListOf("a", "b"))) shouldBeEqualTo listOf("a", "b")
    }

    @Test
    fun fixDevToolsSerializer_replacesSpringDevToolsSerializer() {
        val settings = FrameworkSettings(application)
        settings.serializer = SpringDevToolsSerializer()
        settings.fixDevToolsSerializer()
        settings.serializer shouldBeInstanceOf DevToolsSerializer::class
    }

    @Test
    fun fixDevToolsSerializer_keepsOtherSerializer() {
        val settings = FrameworkSettings(application)
        val javaSerializer = JavaSerializer("app")
        settings.serializer = javaSerializer
        settings.fixDevToolsSerializer()
        settings.serializer shouldBeEqualTo javaSerializer
    }

    private fun <T> withContextClassLoader(loader: ClassLoader, block: () -> T): T {
        val thread = Thread.currentThread()
        val original = thread.contextClassLoader
        thread.contextClassLoader = loader
        try {
            return block()
        } finally {
            thread.contextClassLoader = original
        }
    }
}
