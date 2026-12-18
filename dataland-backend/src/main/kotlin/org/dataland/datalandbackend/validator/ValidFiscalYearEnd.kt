package org.dataland.datalandbackend.validator

import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import org.dataland.datalandbackendutils.utils.FiscalYearEndUtils
import kotlin.reflect.KClass

/**
 * Annotation for validating fiscal year-end strings in the format "dd-MMM" (e.g., "31-Mar").
 */
@Target(
    AnnotationTarget.FIELD,
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.PROPERTY_GETTER,
)
@Constraint(validatedBy = [FiscalYearEndValidator::class])
annotation class ValidFiscalYearEnd(
    val message: String = "must be in format dd-MMM (e.g. \"31-Mar\") and represent a valid calendar date; 29-Feb is stored as 28-Feb",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

/**
 * Validator for fiscal year-end strings in the format "dd-MMM" (e.g., "31-Mar").
 *     Valid:
 *     - 01–31 for Jan, Mar, May, Jul, Aug, Oct, Dec
 *     - 01–30 for Apr, Jun, Sep, Nov
 *     - 01–29 for Feb (29-Feb is normalized to 28-Feb when stored)
 * Ensures the date is valid according to month-specific day limits.
 */
class FiscalYearEndValidator : ConstraintValidator<ValidFiscalYearEnd, String?> {
    override fun isValid(
        value: String?,
        context: ConstraintValidatorContext,
    ): Boolean = value?.let { FiscalYearEndUtils.isValid(it) } ?: true
}
