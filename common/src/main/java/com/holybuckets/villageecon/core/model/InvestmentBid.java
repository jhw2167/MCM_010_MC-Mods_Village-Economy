package com.holybuckets.villageecon.core.model;

public record InvestmentBid(Mayor mayor, ActiveSpecialist candidate, int halfCycles,
    float marketValue, float subjectiveValue, float cost) {

}
