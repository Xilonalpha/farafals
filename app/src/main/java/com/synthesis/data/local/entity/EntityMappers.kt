package com.synthesis.data.local.entity

import com.synthesis.domain.model.Investigation
import com.synthesis.domain.model.Discovery
import com.synthesis.data.local.mapper.toDomain

// Keep one canonical decoder, including persisted discovery metadata.
fun InvestigationEntity.toDomainModel(): Investigation = toDomain()
fun DiscoveryEntity.toDomainModel(): Discovery = toDomain()
