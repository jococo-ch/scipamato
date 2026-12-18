package ch.difty.scipamato.core.web.paper.result

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.core.spec.style.FunSpec
import org.springframework.core.io.ClassPathResource
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

private const val BASE = "ch/difty/scipamato/core/web/paper/result/ResultPanel"

internal class ResultPanelLabelsTest : FunSpec({

    test("the German labels are valid UTF-8") {
        val bytes = ClassPathResource("${BASE}_de.utf8.properties").contentAsByteArray
        val decoder = Charsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)

        shouldNotThrowAny { decoder.decode(ByteBuffer.wrap(bytes)) }
    }
})
