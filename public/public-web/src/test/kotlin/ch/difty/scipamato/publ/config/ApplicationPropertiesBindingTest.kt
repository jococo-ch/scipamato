package ch.difty.scipamato.publ.config

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.core.spec.style.FunSpec
import org.springframework.boot.context.properties.bind.BindHandler
import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.bind.handler.NoUnboundElementsBindHandler
import org.springframework.boot.context.properties.source.ConfigurationPropertySources
import org.springframework.boot.env.PropertiesPropertySourceLoader
import org.springframework.core.io.ClassPathResource

internal class ApplicationPropertiesBindingTest : FunSpec({

    test("every scipamato property in application.properties binds to ScipamatoProperties") {
        val sources = PropertiesPropertySourceLoader().load("application", ClassPathResource("application.properties"))
        val binder = Binder(ConfigurationPropertySources.from(sources))

        shouldNotThrowAny {
            binder.bind("scipamato", Bindable.ofInstance(ScipamatoProperties()), NoUnboundElementsBindHandler(BindHandler.DEFAULT))
        }
    }
})
