package com.turnogrid.escalas.service;

import com.turnogrid.escalas.config.AppProperties;
import com.turnogrid.escalas.domain.Holiday;
import com.turnogrid.escalas.domain.enums.HolidayScope;
import com.turnogrid.escalas.dto.HolidayImportResponse;
import com.turnogrid.escalas.exception.BusinessRuleException;
import com.turnogrid.escalas.repository.HolidayRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class HolidayImportService {

    private static final Logger log = LoggerFactory.getLogger(HolidayImportService.class);

    public static final String SOURCE_BRASIL_API = "BRASIL_API";
    public static final String SOURCE_FALLBACK = "CALCULO_NACIONAL_FALLBACK";

    private final HolidayRepository holidayRepository;
    private final AuditService auditService;
    private final AppProperties appProperties;
    private final RestClient restClient;

    public record ExternalHolidayItem(String date, String name, String type) {}

    public HolidayImportService(
            HolidayRepository holidayRepository,
            AuditService auditService,
            AppProperties appProperties) {
        this.holidayRepository = holidayRepository;
        this.auditService = auditService;
        this.appProperties = appProperties;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(8));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * Importa feriados nacionais brasileiros para o ano informado (ex.: 2027).
     * Consulta a BrasilAPI (configurável via HOLIDAYS_API_URL) e, em caso de indisponibilidade
     * de rede, utiliza o cálculo algorítmico oficial de feriados nacionais como fallback.
     * A operação é idempotente: datas já cadastradas são ignoradas sem gerar erro.
     */
    @Transactional
    public HolidayImportResponse importNationalHolidays(int year) {
        if (year < 2020 || year > 2100) {
            throw new BusinessRuleException("INVALID_YEAR", "Informe um ano válido entre 2020 e 2100.");
        }

        String source;
        List<ExternalHolidayItem> fetched;
        try {
            fetched = fetchFromExternalApi(year);
            if (fetched == null || fetched.isEmpty()) {
                throw new IllegalStateException("Resposta vazia da API externa de feriados.");
            }
            source = SOURCE_BRASIL_API;
        } catch (Exception ex) {
            log.warn("Falha ao consultar API externa de feriados para {}: {}. Usando cálculo nacional local.", year, ex.getMessage());
            fetched = calculateBrazilianNationalHolidays(year);
            source = SOURCE_FALLBACK;
        }

        List<Holiday> imported = new ArrayList<>();
        int skipped = 0;

        for (ExternalHolidayItem item : fetched) {
            if (item == null || item.date() == null || item.name() == null || item.name().isBlank()) {
                continue;
            }
            LocalDate date = LocalDate.parse(item.date().trim());
            if (holidayRepository.existsByData(date)) {
                skipped++;
                continue;
            }
            Holiday saved = holidayRepository.save(
                    new Holiday(null, date, item.name().trim(), HolidayScope.NACIONAL)
            );
            imported.add(saved);
        }

        imported.sort(Comparator.comparing(Holiday::getData));

        auditService.record(
                "Holiday",
                "IMPORT:" + year,
                "IMPORT",
                null,
                "ano=" + year + ", fonte=" + source + ", importados=" + imported.size() + ", ignorados=" + skipped
        );

        return new HolidayImportResponse(year, source, imported.size(), skipped, imported);
    }

    /**
     * Busca feriados na API externa configurada (padrão: BrasilAPI).
     * Separado em método protected para facilitar testes unitários.
     */
    protected List<ExternalHolidayItem> fetchFromExternalApi(int year) {
        String url = appProperties.getHolidays().getApiUrl();
        return restClient.get()
                .uri(url, year)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    /**
     * Calcula os feriados nacionais brasileiros (fixos e móveis baseados na Páscoa)
     * para uso como fallback offline.
     */
    public List<ExternalHolidayItem> calculateBrazilianNationalHolidays(int year) {
        LocalDate easter = computeEasterSunday(year);
        LocalDate carnaval = easter.minusDays(47);
        LocalDate goodFriday = easter.minusDays(2);
        LocalDate corpusChristi = easter.plusDays(60);

        List<ExternalHolidayItem> list = new ArrayList<>();
        list.add(item(LocalDate.of(year, 1, 1), "Confraternização Universal"));
        list.add(item(carnaval, "Carnaval"));
        list.add(item(goodFriday, "Sexta-feira Santa"));
        list.add(item(easter, "Páscoa"));
        list.add(item(LocalDate.of(year, 4, 21), "Tiradentes"));
        list.add(item(LocalDate.of(year, 5, 1), "Dia do Trabalho"));
        list.add(item(corpusChristi, "Corpus Christi"));
        list.add(item(LocalDate.of(year, 9, 7), "Independência do Brasil"));
        list.add(item(LocalDate.of(year, 10, 12), "Nossa Senhora Aparecida"));
        list.add(item(LocalDate.of(year, 11, 2), "Finados"));
        list.add(item(LocalDate.of(year, 11, 15), "Proclamação da República"));
        list.add(item(LocalDate.of(year, 11, 20), "Dia Nacional de Zumbi e da Consciência Negra"));
        list.add(item(LocalDate.of(year, 12, 25), "Natal"));
        list.sort(Comparator.comparing(ExternalHolidayItem::date));
        return list;
    }

    /**
     * Algoritmo de Meeus/Jones/Butcher para o Domingo de Páscoa no calendário gregoriano.
     */
    public static LocalDate computeEasterSunday(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(year, month, day);
    }

    private ExternalHolidayItem item(LocalDate date, String name) {
        return new ExternalHolidayItem(date.toString(), name, "national");
    }
}
