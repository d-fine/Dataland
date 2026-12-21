package org.dataland.datalandbackend.repositories

import org.dataland.datalandbackend.entities.CompanyIdentifierEntity
import org.dataland.datalandbackend.entities.CompanyIdentifierEntityId
import org.dataland.datalandbackend.entities.StoredCompanyEntity
import org.dataland.datalandbackend.model.enums.company.IdentifierType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

/**
 * A JPA interface for accessing the CompanyIdentifier Entity
 */
interface CompanyIdentifierRepository : JpaRepository<CompanyIdentifierEntity, CompanyIdentifierEntityId> {
    /**
     * Retrieve an entry based on the identifier value
     */
    fun getFirstByIdentifierValueIs(identifierValue: String): CompanyIdentifierEntity?

    /**
     * Auto generated function to obtain all company identifiers of a certain type given a collection of companies.
     */
    fun findCompanyIdentifierEntitiesByCompanyInAndIdentifierTypeIs(
        companies: Collection<StoredCompanyEntity>,
        identifierType: IdentifierType,
    ): MutableList<CompanyIdentifierEntity>

    /**
     * Retrieves all identifiers of the companies with the given IDs, except for identifiers of the excluded type.
     */
    @Query(
        "SELECT identifier FROM CompanyIdentifierEntity identifier " +
            "WHERE identifier.company.companyId IN :companyIds AND identifier.identifierType <> :excludedType",
    )
    fun findAllByCompanyIdsExcludingType(
        @Param("companyIds") companyIds: Collection<String>,
        @Param("excludedType") excludedType: IdentifierType,
    ): List<CompanyIdentifierEntity>

    /**
     * Retrieves the identifiers of the given type and values together with their companies in a single query.
     */
    @Query(
        "SELECT identifier FROM CompanyIdentifierEntity identifier JOIN FETCH identifier.company " +
            "WHERE identifier.identifierType = :identifierType AND identifier.identifierValue IN :identifierValues",
    )
    fun findAllWithCompanyByTypeAndValues(
        @Param("identifierType") identifierType: IdentifierType,
        @Param("identifierValues") identifierValues: Collection<String>,
    ): List<CompanyIdentifierEntity>
}
