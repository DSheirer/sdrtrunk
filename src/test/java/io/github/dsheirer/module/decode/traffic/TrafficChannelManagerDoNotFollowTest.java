package io.github.dsheirer.module.decode.traffic;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.alias.id.talkgroup.TalkgroupRange;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.patch.PatchGroup;
import io.github.dsheirer.module.decode.p25.identifier.patch.APCO25PatchGroup;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.protocol.Protocol;
import org.junit.jupiter.api.Test;

/**
 * Verifies the Do Not Follow alias check that traffic channel managers make before allocating a traffic channel.
 */
class TrafficChannelManagerDoNotFollowTest
{
    private static final int FOLLOWED = 100;
    private static final int DO_NOT_FOLLOW = 300;
    private static final int UNALIASED = 200;

    private static class TestManager extends TrafficChannelManager
    {
        @Override protected void processControlFrequencyUpdate(long previous, long current, Channel channel) {}
        @Override public void reset() {}
        @Override public void start() {}
        @Override public void stop() {}
    }

    private static TestManager manager(boolean doNotFollowUnaliased)
    {
        AliasList aliasList = new AliasList("test");

        Alias followed = new Alias("Followed");
        followed.addAliasID(new Talkgroup(Protocol.APCO25, FOLLOWED));
        aliasList.addAlias(followed);

        Alias doNotFollow = new Alias("Do Not Follow");
        doNotFollow.addAliasID(new Talkgroup(Protocol.APCO25, DO_NOT_FOLLOW));
        doNotFollow.setDoNotFollow(true);
        aliasList.addAlias(doNotFollow);

        if(doNotFollowUnaliased)
        {
            Alias unaliased = new Alias("Unaliased");
            unaliased.addAliasID(new TalkgroupRange(Protocol.APCO25, 1, 65535));
            unaliased.setDoNotFollow(true);
            aliasList.addAlias(unaliased);
        }

        TestManager manager = new TestManager();
        manager.setAliasList(aliasList);
        return manager;
    }

    private static APCO25PatchGroup patch(int supergroup, int... talkgroups)
    {
        PatchGroup patchGroup = new PatchGroup(APCO25Talkgroup.create(supergroup));

        for(int talkgroup: talkgroups)
        {
            patchGroup.addPatchedTalkgroup(APCO25Talkgroup.create(talkgroup));
        }

        return APCO25PatchGroup.create(patchGroup);
    }

    @Test
    void talkgroups()
    {
        TestManager manager = manager(false);
        assertFalse(manager.isDoNotFollow(APCO25Talkgroup.create(FOLLOWED)));
        assertTrue(manager.isDoNotFollow(APCO25Talkgroup.create(DO_NOT_FOLLOW)));
        assertFalse(manager.isDoNotFollow(APCO25Talkgroup.create(UNALIASED)));
        assertFalse(manager.isDoNotFollow(null));
    }

    @Test
    void doNotFollowRangeOnlyMatchesUnaliasedTalkgroups()
    {
        TestManager manager = manager(true);
        assertFalse(manager.isDoNotFollow(APCO25Talkgroup.create(FOLLOWED)));
        assertTrue(manager.isDoNotFollow(APCO25Talkgroup.create(UNALIASED)));
    }

    @Test
    void patchGroupIsFollowedWhenAnyMemberIsFollowed()
    {
        TestManager manager = manager(true);
        assertFalse(manager.isDoNotFollow(patch(UNALIASED, DO_NOT_FOLLOW, FOLLOWED)));
        assertTrue(manager.isDoNotFollow(patch(UNALIASED, DO_NOT_FOLLOW, UNALIASED + 1)));
    }

    @Test
    void noAliasListFollowsEverything()
    {
        TestManager manager = new TestManager();
        assertFalse(manager.isDoNotFollow(APCO25Talkgroup.create(DO_NOT_FOLLOW)));
    }
}
