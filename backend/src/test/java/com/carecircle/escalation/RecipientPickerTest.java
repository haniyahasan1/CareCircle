package com.carecircle.escalation;

import com.carecircle.circle.Role;
import com.carecircle.escalation.RecipientPicker.ChainMember;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class RecipientPickerTest {

    private static final ChainMember SARA = new ChainMember(1L, "Sara", "+15550000001", Role.ADMIN);
    private static final ChainMember OMAR = new ChainMember(2L, "Omar", "+15550000002", Role.CAREGIVER);
    private static final ChainMember PRIYA = new ChainMember(3L, "Priya", "+15550000003", Role.CAREGIVER);
    private static final List<ChainMember> CHAIN = List.of(SARA, OMAR, PRIYA);

    private static String name(Optional<ChainMember> member) {
        return member.map(ChainMember::name).orElse("nobody");
    }

    @Test
    void stepOneGoesToTheAssignedCaregiver() {
        assertThat(name(RecipientPicker.pick(1, CHAIN, OMAR.userId(), null))).isEqualTo("Omar");
    }

    @Test
    void stepOneGoesToTheFirstInTheOrderWhenNobodyIsAssigned() {
        assertThat(name(RecipientPicker.pick(1, CHAIN, null, null))).isEqualTo("Sara");
    }

    @Test
    void stepOneIgnoresAnAssigneeWhoIsNoLongerInTheChain() {
        assertThat(name(RecipientPicker.pick(1, CHAIN, 99L, null))).isEqualTo("Sara");
    }

    @Test
    void stepTwoGoesToTheNextPersonAfterStepOne() {
        assertThat(name(RecipientPicker.pick(2, CHAIN, null, OMAR.userId()))).isEqualTo("Priya");
    }

    @Test
    void stepTwoWrapsAroundFromTheEndOfTheOrder() {
        assertThat(name(RecipientPicker.pick(2, CHAIN, null, PRIYA.userId()))).isEqualTo("Sara");
    }

    @Test
    void stepThreeGoesToTheFirstAdminEvenIfTheyWereContactedBefore() {
        List<ChainMember> caregiverFirst = List.of(OMAR, SARA, PRIYA);
        assertThat(name(RecipientPicker.pick(3, caregiverFirst, null, null))).isEqualTo("Sara");
    }

    @Test
    void aChainOfOneHasNobodyElseForStepTwo() {
        assertThat(RecipientPicker.pick(2, List.of(SARA), null, SARA.userId())).isEmpty();
        assertThat(RecipientPicker.pick(1, List.of(), null, null)).isEmpty();
    }
}
