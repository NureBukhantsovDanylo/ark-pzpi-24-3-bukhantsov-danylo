package com.nure.rehabequipment.events.repository;

import com.nure.rehabequipment.events.entity.EventDecision;
import com.nure.rehabequipment.events.entity.EventDecisionId;

import org.springframework.data.jpa.repository.JpaRepository;

public interface EventDecisionRepository extends JpaRepository<EventDecision, EventDecisionId> {}
