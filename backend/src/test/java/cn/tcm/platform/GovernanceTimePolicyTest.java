package cn.tcm.platform;

import cn.tcm.platform.community.domain.GovernanceTimePolicy;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class GovernanceTimePolicyTest {
 @Test void shanghaiDayZeroAndExclusiveDayEightAreNot168Hours(){
  Instant notice=Instant.parse("2026-11-25T15:59:59.999Z"),deadline=GovernanceTimePolicy.appealDeadline(notice);
  assertThat(deadline).isEqualTo(Instant.parse("2026-12-02T16:00:00Z"));
  assertThat(GovernanceTimePolicy.withinWindow(deadline.minusNanos(1),deadline)).isTrue();
  assertThat(GovernanceTimePolicy.withinWindow(deadline,deadline)).isFalse();
  assertThat(GovernanceTimePolicy.withinWindow(deadline.plusMillis(1),deadline)).isFalse();
  assertThat(GovernanceTimePolicy.appealDeadline(notice.minusSeconds(3600))).isEqualTo(deadline);
  assertThat(GovernanceTimePolicy.appealDeadline(notice.plusMillis(1))).isEqualTo(deadline.plus(Duration.ofDays(1)));
 }
 @Test void yearAndLeapDayBoundariesAreCalendarBased(){
  assertThat(GovernanceTimePolicy.appealDeadline(Instant.parse("2026-12-31T12:00:00Z"))).isEqualTo(Instant.parse("2027-01-07T16:00:00Z"));
  assertThat(GovernanceTimePolicy.appealDeadline(Instant.parse("2028-02-28T12:00:00Z"))).isEqualTo(Instant.parse("2028-03-06T16:00:00Z"));
  assertThat(GovernanceTimePolicy.withinWindow(Instant.now(),null)).isFalse();
 }
 @Test void reminderCountsOnlyConfiguredWorkingDatesAndStaysUnsetWithoutEnoughCalendar(){
  var days=new TreeSet<>(List.of(LocalDate.parse("2026-12-07"),LocalDate.parse("2026-12-09"),LocalDate.parse("2026-12-12")));
  assertThat(GovernanceTimePolicy.reviewReminder(Instant.parse("2026-12-05T12:00:00Z"),days)).contains(Instant.parse("2026-12-12T16:00:00Z"));
  assertThat(GovernanceTimePolicy.reviewReminder(Instant.parse("2026-12-07T12:00:00Z"),days)).isEmpty();
  assertThat(GovernanceTimePolicy.reviewReminder(Instant.now(),new TreeSet<>())).isEmpty();
 }
}
