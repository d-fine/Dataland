package org.dataland.datalandcompanyservice.repository

import org.dataland.datalandcompanyservice.entity.ProxySearchResultEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

/**
 * JPA repository for the stored proxy search results, keyed by company ID.
 */
@Repository
interface ProxySearchResultRepository : JpaRepository<ProxySearchResultEntity, String>
