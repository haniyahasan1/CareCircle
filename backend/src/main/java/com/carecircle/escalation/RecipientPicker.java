package com.carecircle.escalation;

import com.carecircle.circle.Role;

import java.util.List;
import java.util.Optional;

/**
 * Who gets each missed-dose alert. Pure logic (no database), so it's unit tested on its own.
 *
 * <ol>
 *   <li><b>Step 1</b>: the caregiver assigned to the dose's schedule, or if nobody is assigned,
 *       the first person in the circle's alert order.</li>
 *   <li><b>Step 2</b>: the next person in the alert order after the step-1 person (wrapping
 *       around to the start), skipping the step-1 person.</li>
 *   <li><b>Step 3</b>: the first admin in the alert order.</li>
 * </ol>
 * The alert order (escalation chain) is set on the Caregivers page and holds every admin and
 * caregiver, in order.
 */
final class RecipientPicker {

    private RecipientPicker() {
    }

    /** One person in the chain. {@code phone} may be null (they didn't give a number). */
    record ChainMember(Long userId, String name, String phone, Role role) {
    }

    /**
     * @param chain              the alert order, first contacted first
     * @param assignedUserId     the schedule's assigned caregiver, or null
     * @param stepOneRecipientId who got step 1 (for step 2), or null
     */
    static Optional<ChainMember> pick(int step, List<ChainMember> chain, Long assignedUserId,
                                      Long stepOneRecipientId) {
        if (chain.isEmpty()) {
            return Optional.empty();
        }
        return switch (step) {
            case 1 -> chain.stream()
                    .filter(member -> member.userId().equals(assignedUserId))
                    .findFirst()
                    .or(() -> Optional.of(chain.getFirst()));
            case 2 -> nextAfter(chain, stepOneRecipientId);
            case 3 -> chain.stream().filter(member -> member.role() == Role.ADMIN).findFirst();
            default -> throw new IllegalArgumentException("Escalation steps are 1 to 3, not " + step);
        };
    }

    /** The first person after {@code userId} in chain order (wrapping around) who isn't them. */
    private static Optional<ChainMember> nextAfter(List<ChainMember> chain, Long userId) {
        int start = -1;
        for (int i = 0; i < chain.size(); i++) {
            if (chain.get(i).userId().equals(userId)) {
                start = i;
            }
        }
        for (int offset = 1; offset <= chain.size(); offset++) {
            ChainMember candidate = chain.get(Math.floorMod(start + offset, chain.size()));
            if (!candidate.userId().equals(userId)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty(); // the chain is just that one person
    }
}
