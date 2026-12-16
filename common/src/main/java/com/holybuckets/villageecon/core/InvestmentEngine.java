package com.holybuckets.villageecon.core;

import com.holybuckets.villageecon.config.ModConfig;
import com.holybuckets.villageecon.config.VillageEconConfig;
import com.holybuckets.villageecon.config.VillageSpecialistConfig;
import com.holybuckets.villageecon.core.model.InvestmentBid;
import com.holybuckets.villageecon.core.model.Mayor;
import com.holybuckets.villageecon.core.model.Specialist;

import java.util.*;

public final class InvestmentEngine {

    public static final String CLASS_ID = "037";

    private static final Comparator<InvestmentBid> BID_ORDER = Comparator
        .comparingInt(InvestmentBid::halfCycles).reversed()
        .thenComparingInt(bid -> bid.mayor().getVillageLevel())
        .thenComparingDouble(bid -> bid.mayor().getTotalCurrency());

    private InvestmentEngine() { }


    /**
     * Processes all possible investments for the upcoming cycle:
     * - an investment represents a sum of emeralds to be paid (voided into the ether) which rewards
     * the village with a specialist
     * - The sum of emeralds is calculated such that the village earns their payment back after
     * about 2 full cycles
     * - The mayors bid against each other for a given specialist, highest bid wins
     * - Bids are in terms of half cycles - not emeralds directly, so smaller villages can compete
     * with largeer ones
     *
     * @param mayors
     */
    public static void runInvestments(Collection<Mayor> mayors)
    {
        VillageSpecialistConfig config = ModConfig.getInstance().getSpecialistConfig();
        if (config == null || mayors == null || mayors.isEmpty()) return;

        List<InvestmentBid> bidList = new ArrayList<>();
        //Every village makes a bid on a potential specialist upgrade, organized by bid price descending
        for (Specialist specialist : config.getSpecialists()) {
            for (Mayor mayor : mayors) {
                InvestmentBid bid = mayor.makeInvestmentBid(specialist);
                if (bid != null) bidList.add(bid);
            }
        }

        //sort all bids for all specialist by who is willing to pay the most
        bidList.sort(BID_ORDER);
        Set<Mayor> invested = new HashSet<>();
        Set<Specialist> investedType = new HashSet<>();
        for (InvestmentBid bid : bidList)
        {
            if( invested.contains(bid.mayor()) ) continue;
            if(investedType.contains(bid.candidate().getSpecialist())) continue;

            if( !bid.mayor().acceptInvestment(bid) ) continue;
            invested.add(bid.mayor());
            investedType.add(bid.candidate().getSpecialist());
        }
    }
}
