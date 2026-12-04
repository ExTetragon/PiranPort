package com.lex0v0.piranport.domain.abyssal;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// 纯服务端编队模板数据包模型（data/<ns>/piranport/abyssal_fleets/*.json）。
public record AbyssalFleetTemplate(
        ResourceLocation id,
        AbyssalFormationType formation,
        boolean allowFlagshipHandover,
        AbyssalFriendlyFireSpec friendlyFireOverride,
        List<AbyssalFleetMemberSpec> members
) {
    public AbyssalFleetTemplate {
        Objects.requireNonNull(id, "id");
        formation = formation == null ? AbyssalFormationType.DOUBLE_LINE : formation;
        friendlyFireOverride = friendlyFireOverride == null ? AbyssalFriendlyFireSpec.INHERIT : friendlyFireOverride;
        members = members == null ? List.of() : List.copyOf(members);
        if (members.isEmpty()) {
            throw new IllegalArgumentException("AbyssalFleetTemplate must have at least one member: " + id);
        }
    }

    public List<AbyssalFleetMemberSpec> membersForDifficulty(int difficultyId) {
        if (difficultyId <= 0) return List.of();
        List<AbyssalFleetMemberSpec> result = new ArrayList<>(members.size());
        for (AbyssalFleetMemberSpec member : members) {
            if (member.matchesDifficultyId(difficultyId)) {
                result.add(member);
            }
        }
        return List.copyOf(result);
    }

    public int flagshipMemberIndex(List<AbyssalFleetMemberSpec> resolvedMembers) {
        for (int i = 0; i < resolvedMembers.size(); i++) {
            if (resolvedMembers.get(i).role() == AbyssalFormationRole.FLAGSHIP) {
                return i;
            }
        }
        for (int i = 0; i < resolvedMembers.size(); i++) {
            if (resolvedMembers.get(i).flagshipCandidate()) {
                return i;
            }
        }
        return resolvedMembers.isEmpty() ? -1 : 0;
    }

    public AbyssalFormationType resolveFormation(@Nullable AbyssalFormationType override) {
        return override != null ? override : formation;
    }
}
