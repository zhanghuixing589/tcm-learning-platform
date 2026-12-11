package cn.tcm.platform.community.domain;

import java.time.*;
import java.util.*;

/** Notice day zero is a Shanghai calendar day, never an elapsed 168-hour timer. */
public final class GovernanceTimePolicy {
 public static final ZoneId ZONE=ZoneId.of("Asia/Shanghai");
 private GovernanceTimePolicy() {}
 public static Instant appealDeadline(Instant notice){return notice.atZone(ZONE).toLocalDate().plusDays(8).atStartOfDay(ZONE).toInstant();}
 public static boolean withinWindow(Instant now,Instant exclusiveDeadline){return exclusiveDeadline!=null&&now.isBefore(exclusiveDeadline);}
 /** Only explicitly supplied working dates count. No weekday/holiday assumptions. */
 public static Optional<Instant> reviewReminder(Instant submitted,SortedSet<LocalDate> workingDates){
  return workingDates.tailSet(submitted.atZone(ZONE).toLocalDate().plusDays(1)).stream().skip(2).findFirst().map(d->d.plusDays(1).atStartOfDay(ZONE).toInstant());
 }
}
