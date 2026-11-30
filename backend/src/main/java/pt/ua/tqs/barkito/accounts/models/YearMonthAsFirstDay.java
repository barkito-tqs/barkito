package pt.ua.tqs.barkito.accounts.models;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.LocalDate;
import java.time.YearMonth;

/** Stores a month in a {@code date} column as its first day. */
@Converter
public class YearMonthAsFirstDay implements AttributeConverter<YearMonth, LocalDate> {

  @Override
  public LocalDate convertToDatabaseColumn(YearMonth month) {
    return month == null ? null : month.atDay(1);
  }

  @Override
  public YearMonth convertToEntityAttribute(LocalDate day) {
    return day == null ? null : YearMonth.from(day);
  }
}
