package org.dataland.datalandbackend.services.dataPoints

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.module.kotlin.readValue
import org.dataland.datalandbackend.model.datapoints.ExtendedDataPoint
import org.dataland.datalandbackend.model.datapoints.UploadedDataPoint
import org.dataland.datalandbackend.model.datapoints.extended.ExtendedCurrencyDataPoint
import org.dataland.datalandbackend.model.documents.ExtendedDocumentReference
import org.dataland.datalandbackend.model.enums.data.QualityOptions
import org.dataland.datalandbackend.services.dataPoints.DataPointConversionCreateCommentTest.Companion.DATA_POINT_WAS_MAPPED_COMMENT
import org.dataland.datalandbackend.services.dataPoints.DataPointConversionCreateCommentTest.Companion.ORIGINAL_COMMENT
import org.dataland.datalandbackend.services.datapoints.DataPointConversion
import org.dataland.datalandbackend.services.datapoints.applyTransformation
import org.dataland.datalandbackend.services.datapoints.mergeDataSources
import org.dataland.datalandbackend.services.datapoints.mergeQuality
import org.dataland.datalandbackend.utils.SOURCE_FRAMEWORK_ID
import org.dataland.datalandbackend.utils.SOURCE_FRAMEWORK_NAME
import org.dataland.datalandbackend.utils.TestResourceFileReader
import org.dataland.datalandbackend.utils.assertBigDecimalEquals
import org.dataland.datalandbackend.utils.createCommentSourceFrameworksByType
import org.dataland.datalandbackend.utils.createCommentSpecs
import org.dataland.datalandbackend.utils.createDummyUploadedDataPoint
import org.dataland.datalandbackend.utils.createFrameworkSpecification
import org.dataland.datalandbackend.utils.createUploadedDataPoint
import org.dataland.datalandbackend.utils.dummySpecs
import org.dataland.datalandbackend.utils.sourceBlock
import org.dataland.datalandbackend.utils.sourceFrameworksByType
import org.dataland.datalandbackend.utils.sourcesSection
import org.dataland.datalandbackendutils.model.DataPointType
import org.dataland.datalandbackendutils.utils.JsonUtils.defaultObjectMapper
import org.dataland.specificationservice.openApiClient.model.DataPointTypeSpecification
import org.dataland.specificationservice.openApiClient.model.IdWithRef
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.time.LocalDate
import java.util.stream.Stream

class DataPointConversionTest {
    private val currencyRef = IdWithRef(id = "extendedCurrency", ref = "dummy")
    private val currencyTargetType = "currencyTargetType"
    private val sourceFrameworkName = SOURCE_FRAMEWORK_NAME
    private val currencySpecs =
        dummySpecs +
            (
                currencyTargetType to
                    DataPointTypeSpecification(
                        dataPointType = IdWithRef(id = currencyTargetType, ref = "dummy"),
                        name = "currency target",
                        businessDefinition = "dummy",
                        dataPointBaseType = currencyRef,
                        usedBy = emptyList(),
                        calculationRules = emptyList(),
                    )
            )

    companion object {
        @JvmStatic
        fun provideQualityOptions(): Stream<Arguments> =
            Stream.of(
                Arguments.of(listOf(QualityOptions.Reported), QualityOptions.Reported),
                Arguments.of(listOf(null), null),
                Arguments.of(listOf(QualityOptions.Incomplete, QualityOptions.Reported), QualityOptions.Incomplete),
                Arguments.of(listOf(null, QualityOptions.Reported), null),
                Arguments
                    .of(
                        listOf(QualityOptions.Audited, QualityOptions.Reported, QualityOptions.NoDataFound),
                        QualityOptions.NoDataFound,
                    ),
            )

        @JvmStatic
        fun provideDataSources(): Stream<Arguments> {
            val smallerReference =
                ExtendedDocumentReference(
                    fileReference = "50abc",
                    fileName = "fileName1",
                    page = "1",
                    publicationDate = LocalDate.of(2024, 1, 1),
                )
            val largerReference =
                ExtendedDocumentReference(
                    fileReference = "88bed",
                    fileName = "fileName2",
                    page = "5",
                    publicationDate = LocalDate.of(2025, 6, 1),
                )
            val expectedMerged =
                ExtendedDocumentReference(
                    fileReference = "50abc",
                    fileName = "fileName1",
                    page = "1",
                    publicationDate = LocalDate.of(2024, 1, 1),
                )
            return Stream.of(
                Arguments.of(listOf(smallerReference, largerReference), expectedMerged),
                Arguments.of(listOf(largerReference, smallerReference), expectedMerged),
                Arguments.of(emptyList<ExtendedDocumentReference>(), null),
                Arguments.of(listOf(smallerReference), expectedMerged),
            )
        }

        @JvmStatic
        fun provideNumericTransformationResults(): Stream<Arguments> =
            Stream.of(
                Arguments.of(listOf(NUMERIC_DATA_POINT_HALF, NUMERIC_DATA_POINT_ONE), "Sum", "1.5"),
                Arguments.of(
                    listOf(NUMERIC_DATA_POINT_HALF, NUMERIC_DATA_POINT_ONE),
                    "Division",
                    "0.5",
                ),
                Arguments.of(
                    listOf(NUMERIC_DATA_POINT_HALF, NUMERIC_DATA_POINT_ONE),
                    "DivisionByPercent",
                    "50.0",
                ),
            )

        private const val NUMERIC_DATA_POINT_HALF = "json/dataPoints/numericDataPointHalf.json"
        private const val NON_NUMERIC_DATA_POINT = "json/dataPoints/nonNumericDataPoint.json"
        private const val NUMERIC_DATA_POINT_ONE = "json/dataPoints/numericDataPointOne.json"
        private const val DATA_POINT_WITHOUT_VALUE = "json/dataPoints/dataPointWithoutValue.json"
        private const val NUMERICA_DATA_POINT_ZERO = "json/dataPoints/numericDataPointZero.json"
    }

    @ParameterizedTest
    @MethodSource("provideNumericTransformationResults")
    fun `check that numeric transformations work as expected`(
        inputFixturePaths: List<String>,
        conversionMethod: String,
        expectedValue: String,
    ) {
        val firstDataPoint =
            TestResourceFileReader.getKotlinObject<ExtendedDataPoint<BigDecimal>>(inputFixturePaths.first())
        val inputs =
            inputFixturePaths.map { fixturePath ->
                createUploadedDataPoint(TestResourceFileReader.getJsonString(fixturePath))
            }
        val result =
            defaultObjectMapper.readValue<ExtendedDataPoint<BigDecimal>>(
                applyTransformation(inputs, "dummy", conversionMethod, dummySpecs, sourceFrameworksByType).dataPoint,
            )

        assertBigDecimalEquals(expectedValue, result.value)
        assertEquals(firstDataPoint.dataSource, result.dataSource)
    }

    @Test
    fun `check that summation of currency data points preserves the currency`() {
        val firstInput = createUploadedDataPoint(createCurrencyDataPoint("0.5", "EUR"))
        val secondInput = createUploadedDataPoint(createCurrencyDataPoint("1.0", "EUR"))
        val result =
            defaultObjectMapper.readValue<ExtendedCurrencyDataPoint>(
                applyTransformation(
                    listOf(firstInput, secondInput),
                    currencyTargetType,
                    "Sum",
                    currencySpecs,
                    sourceFrameworksByType,
                ).dataPoint,
            )
        assertBigDecimalEquals("1.5", result.value)
        assertEquals("EUR", result.currency)
    }

    @Test
    fun `check that summation of currency data points rejects mixed currencies`() {
        val firstInput = createUploadedDataPoint(createCurrencyDataPoint("0.5", "EUR"))
        val secondInput = createUploadedDataPoint(createCurrencyDataPoint("1.0", "USD"))
        assertThrows<IllegalArgumentException> {
            applyTransformation(
                listOf(firstInput, secondInput),
                currencyTargetType,
                "Sum",
                currencySpecs,
                sourceFrameworksByType,
            )
        }
    }

    @Test
    fun `check that summation of currency data points rejects missing currencies`() {
        val firstInput = createUploadedDataPoint(createCurrencyDataPoint("0.5", null))
        val secondInput = createUploadedDataPoint(createCurrencyDataPoint("1.0", "EUR"))

        assertThrows<IllegalArgumentException> {
            applyTransformation(
                listOf(firstInput, secondInput),
                currencyTargetType,
                "Sum",
                currencySpecs,
                sourceFrameworksByType,
            )
        }
    }

    @Test
    fun `check that summation of data points throws the expected exceptions`() {
        assertThrows<IllegalArgumentException> {
            DataPointConversion.SUM.convert(
                listOf(createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF))),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
        assertThrows<JsonProcessingException> {
            DataPointConversion.SUM.convert(
                listOf(
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NON_NUMERIC_DATA_POINT)),
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                ),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
        assertThrows<IllegalArgumentException> {
            DataPointConversion.SUM.convert(
                listOf(
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(DATA_POINT_WITHOUT_VALUE)),
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                ),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
    }

    @Test
    fun `check that division of data points throws the expected exceptions`() {
        assertThrows<IllegalArgumentException> {
            DataPointConversion.DIVISION.convert(
                listOf(createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF))),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
        assertThrows<IllegalArgumentException> {
            DataPointConversion.DIVISION.convert(
                listOf(
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                ),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
        assertThrows<IllegalArgumentException> {
            DataPointConversion.DIVISION.convert(
                listOf(
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(DATA_POINT_WITHOUT_VALUE)),
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                ),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
        assertThrows<IllegalArgumentException> {
            DataPointConversion.DIVISION.convert(
                listOf(
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERICA_DATA_POINT_ZERO)),
                ),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
    }

    @Test
    fun `check that division of currency data points preserves the numerator currency`() {
        val numerator = createUploadedDataPoint(createCurrencyDataPoint("0.5", "EUR"))
        val denominator = createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_ONE))
        val result =
            defaultObjectMapper.readValue<ExtendedCurrencyDataPoint>(
                applyTransformation(
                    listOf(numerator, denominator),
                    currencyTargetType,
                    "Division",
                    currencySpecs,
                    sourceFrameworksByType,
                ).dataPoint,
            )

        assertBigDecimalEquals("0.5", result.value)
        assertEquals("EUR", result.currency)
    }

    @Test
    fun `check that division of currency data points rejects missing numerator currency`() {
        val numerator = createUploadedDataPoint(createCurrencyDataPoint("0.5", null))
        val denominator = createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_ONE))

        assertThrows<IllegalArgumentException> {
            applyTransformation(
                listOf(numerator, denominator),
                currencyTargetType,
                "Division",
                currencySpecs,
                sourceFrameworksByType,
            )
        }
    }

    @Test
    fun `check that division by percent of currency data points preserves the numerator currency`() {
        val numerator = createUploadedDataPoint(createCurrencyDataPoint("0.5", "EUR"))
        val denominator = createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_ONE))
        val result =
            defaultObjectMapper.readValue<ExtendedCurrencyDataPoint>(
                applyTransformation(
                    listOf(numerator, denominator),
                    currencyTargetType,
                    "DivisionByPercent",
                    currencySpecs,
                    sourceFrameworksByType,
                ).dataPoint,
            )
        assertBigDecimalEquals("50", result.value)
        assertEquals("EUR", result.currency)
    }

    @Test
    fun `check that division by percent of currency data points rejects missing numerator currency`() {
        val numerator = createUploadedDataPoint(createCurrencyDataPoint("0.5", null))
        val denominator = createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_ONE))

        assertThrows<IllegalArgumentException> {
            applyTransformation(
                listOf(numerator, denominator),
                currencyTargetType,
                "DivisionByPercent",
                currencySpecs,
                sourceFrameworksByType,
            )
        }
    }

    @Test
    fun `check that division by percent of data points throws the expected exceptions`() {
        assertThrows<IllegalArgumentException> {
            DataPointConversion.DIVISION_BY_PERCENT.convert(
                listOf(createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF))),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
        assertThrows<IllegalArgumentException> {
            DataPointConversion.DIVISION_BY_PERCENT.convert(
                listOf(
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                ),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
        assertThrows<IllegalArgumentException> {
            DataPointConversion.DIVISION_BY_PERCENT.convert(
                listOf(
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(DATA_POINT_WITHOUT_VALUE)),
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                ),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
        assertThrows<IllegalArgumentException> {
            DataPointConversion.DIVISION_BY_PERCENT.convert(
                listOf(
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERICA_DATA_POINT_ZERO)),
                ),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
    }

    @Test
    fun `check that division and division by percent reject inputs provided as an unordered collection`() {
        val numerator = createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_ONE))
        val denominator = createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF))
        val unorderedInputs = setOf(numerator, denominator)

        assertThrows<IllegalArgumentException> {
            DataPointConversion.DIVISION.convert(unorderedInputs, "dummy", dummySpecs, sourceFrameworksByType)
        }
        assertThrows<IllegalArgumentException> {
            DataPointConversion.DIVISION_BY_PERCENT.convert(unorderedInputs, "dummy", dummySpecs, sourceFrameworksByType)
        }
    }

    @Test
    fun `check that identity conversion works as expected`() {
        val inputDataPoint =
            defaultObjectMapper
                .readValue<ExtendedDataPoint<BigDecimal>>(
                    TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF),
                ).copy(comment = ORIGINAL_COMMENT)
        val input = createUploadedDataPoint(defaultObjectMapper.writeValueAsString(inputDataPoint))
        val result = applyTransformation(listOf(input), "targetType", "Identity", dummySpecs, sourceFrameworksByType)
        val resultDataPoint = defaultObjectMapper.readValue<ExtendedDataPoint<BigDecimal>>(result.dataPoint)
        assert(resultDataPoint.value == inputDataPoint.value)
        assertEquals(
            DATA_POINT_WAS_MAPPED_COMMENT +
                "[1] dummy\n" +
                "+ Framework: $sourceFrameworkName\n" +
                "+ Comment: $ORIGINAL_COMMENT",
            resultDataPoint.comment,
        )
        assert(resultDataPoint.dataSource == inputDataPoint.dataSource)
        assert(result.dataPointType == "targetType")
        assert(result.companyId == input.companyId)
        assert(result.reportingPeriod == input.reportingPeriod)
    }

    @Test
    fun `check that identity conversion of currency data points preserves the currency`() {
        val input = createUploadedDataPoint(createCurrencyDataPoint("0.5", "EUR", "Original currency comment"))
        val result =
            applyTransformation(listOf(input), currencyTargetType, "Identity", currencySpecs, sourceFrameworksByType)
        val resultDataPoint = defaultObjectMapper.readValue<ExtendedCurrencyDataPoint>(result.dataPoint)
        assertBigDecimalEquals("0.5", resultDataPoint.value)
        assertEquals("EUR", resultDataPoint.currency)
        assertEquals(
            DATA_POINT_WAS_MAPPED_COMMENT +
                "[1] dummy\n" +
                "+ Framework: $sourceFrameworkName",
            resultDataPoint.comment,
        )
        assert(result.dataPointType == currencyTargetType)
        assert(result.companyId == input.companyId)
        assert(result.reportingPeriod == input.reportingPeriod)
    }

    @Test
    fun `check that identity conversion throws the expected exceptions`() {
        assertThrows<IllegalArgumentException> {
            DataPointConversion.IDENTITY.convert(emptyList(), "dummy", dummySpecs, sourceFrameworksByType)
        }
        assertThrows<IllegalArgumentException> {
            DataPointConversion.IDENTITY.convert(
                listOf(
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                    createUploadedDataPoint(TestResourceFileReader.getJsonString(NUMERIC_DATA_POINT_HALF)),
                ),
                "dummy",
                dummySpecs,
                sourceFrameworksByType,
            )
        }
    }

    @Test
    fun `check that an unknown conversion method is rejected`() {
        assertThrows<IllegalArgumentException> {
            applyTransformation(emptyList(), "dummy", "NotARealMethod", dummySpecs, sourceFrameworksByType)
        }
    }

    @ParameterizedTest
    @MethodSource("provideQualityOptions")
    fun `check that merging of quality options works as expected`(
        inputs: List<QualityOptions?>,
        expected: QualityOptions?,
    ) {
        assert(mergeQuality(inputs) == expected)
    }

    @ParameterizedTest
    @MethodSource("provideDataSources")
    fun `check that merging of data sources works as expected`(
        inputs: List<ExtendedDocumentReference>,
        expected: ExtendedDocumentReference?,
    ) {
        assert(mergeDataSources(inputs) == expected)
    }

    private fun createCurrencyDataPoint(
        value: String,
        currency: String?,
        comment: String? = null,
    ): String =
        defaultObjectMapper.writeValueAsString(
            ExtendedCurrencyDataPoint(
                value = BigDecimal(value),
                currency = currency,
                quality = QualityOptions.Reported,
                comment = comment,
            ),
        )
}
