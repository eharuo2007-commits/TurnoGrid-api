package com.turnogrid.escalas.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Rules rules = new Rules();
    private Security security = new Security();
    private Holidays holidays = new Holidays();

    public Rules getRules() { return rules; }
    public void setRules(Rules rules) { this.rules = rules; }
    public Security getSecurity() { return security; }
    public void setSecurity(Security security) { this.security = security; }
    public Holidays getHolidays() { return holidays; }
    public void setHolidays(Holidays holidays) { this.holidays = holidays; }

    public static class Rules {
        private int minRestHours = 11;
        private boolean requireSundayOff6x1 = true;

        public int getMinRestHours() { return minRestHours; }
        public void setMinRestHours(int minRestHours) { this.minRestHours = minRestHours; }
        public boolean isRequireSundayOff6x1() { return requireSundayOff6x1; }
        public void setRequireSundayOff6x1(boolean requireSundayOff6x1) { this.requireSundayOff6x1 = requireSundayOff6x1; }
    }

    public static class Security {
        private String allowedOrigins = "http://localhost:8080";

        public String getAllowedOrigins() { return allowedOrigins; }
        public void setAllowedOrigins(String allowedOrigins) { this.allowedOrigins = allowedOrigins; }
    }

    public static class Holidays {
        private String apiUrl = "https://brasilapi.com.br/api/feriados/v1/{year}";

        public String getApiUrl() { return apiUrl; }
        public void setApiUrl(String apiUrl) { this.apiUrl = apiUrl; }
    }
}
