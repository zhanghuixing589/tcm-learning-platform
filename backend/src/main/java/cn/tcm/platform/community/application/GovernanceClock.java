package cn.tcm.platform.community.application;

import cn.tcm.platform.community.domain.GovernanceTimePolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Component
public class GovernanceClock {
 private final Clock clock;private final SortedSet<LocalDate> dates;
 public GovernanceClock(Clock clock,@Value("${tcm.governance.working-dates:}") String workingDates){
  this.clock=clock;var parsed=new TreeSet<LocalDate>();
  if(!workingDates.isBlank())for(String value:workingDates.split(","))parsed.add(LocalDate.parse(value.trim()));
  if(parsed.size()>3660)throw new IllegalArgumentException("Governance working calendar is too large");
  dates=Collections.unmodifiableSortedSet(parsed);
 }
 public Instant now(){return clock.instant().truncatedTo(ChronoUnit.MILLIS);}
 public Instant reminder(Instant submitted){return GovernanceTimePolicy.reviewReminder(submitted,dates).orElse(null);}
 public String calendarSnapshot(){return dates.isEmpty()?null:String.join(",",dates.stream().map(LocalDate::toString).toList());}
 public static LocalDateTime utc(Instant instant){return instant==null?null:LocalDateTime.ofInstant(instant,ZoneOffset.UTC);}
 public static Instant instant(Object value){if(value==null)return null;if(value instanceof java.sql.Timestamp t)return t.toLocalDateTime().toInstant(ZoneOffset.UTC);if(value instanceof LocalDateTime t)return t.toInstant(ZoneOffset.UTC);return Instant.parse(value.toString());}
}
