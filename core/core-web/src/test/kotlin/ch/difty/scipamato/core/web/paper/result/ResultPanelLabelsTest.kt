package ch.difty.scipamato.core.web.paper.result

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.core.spec.style.FunSpec
import org.amshove.kluent.shouldBeEqualTo
import org.springframework.core.io.ClassPathResource
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Properties

private const val BASE = "ch/difty/scipamato/core/web/paper/result/ResultPanel"

private fun keysOf(path: String): Set<String> =
    ClassPathResource(path).inputStream.reader(Charsets.UTF_8).use { reader ->
        Properties()
            .apply { load(reader) }
            .stringPropertyNames()
    }

internal class ResultPanelLabelsTest : FunSpec({

    test("the German labels are valid UTF-8") {
        val bytes = ClassPathResource("${BASE}_de.utf8.properties").contentAsByteArray
        val decoder = Charsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)

        shouldNotThrowAny { decoder.decode(ByteBuffer.wrap(bytes)) }
    }

    test("the German labels define every key of the English ones") {
        val missing = keysOf("$BASE.utf8.properties") - keysOf("${BASE}_de.utf8.properties")

        missing shouldBeEqualTo emptySet()
    }
})
