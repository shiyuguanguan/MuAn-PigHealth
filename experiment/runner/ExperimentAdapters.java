import com.linyi.pig.service.impl.HealthFollowUpServiceImpl;
import com.linyi.pig.service.impl.RiskAssessmentServiceImpl;
import com.linyi.pig.utils.PasswordUtil;
import com.linyi.pig.entity.vo.health.HealthEventPayloadVo;
import com.linyi.pig.entity.vo.health.RiskAssessmentResultVo;
import com.linyi.pig.entity.vo.health.HealthStateVo;

import java.io.FileInputStream;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

/**
 * 实验专用适配器：通过反射调用现有服务中的真实规则与合并方法。
 * 该文件不参与 backend 编译，也不复制业务规则。
 */
public class ExperimentAdapters {

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            throw new IllegalArgumentException("usage: ExperimentAdapters <hash|risk|followup> <value|properties>");
        }
        switch (args[0]) {
            case "hash" -> System.out.println(PasswordUtil.encodePassword(args[1]));
            case "risk" -> runRisk(load(args[1]));
            case "followup" -> runFollowUp(load(args[1]));
            default -> throw new IllegalArgumentException("unsupported mode: " + args[0]);
        }
    }

    private static Properties load(String filename) throws Exception {
        Properties properties = new Properties();
        try (FileInputStream input = new FileInputStream(Path.of(filename).toFile())) {
            properties.load(new java.io.InputStreamReader(input, StandardCharsets.UTF_8));
        }
        return properties;
    }

    private static void runRisk(Properties properties) throws Exception {
        HealthStateVo state = readState(properties, "state.");
        RiskAssessmentServiceImpl service = new RiskAssessmentServiceImpl(null, null, null);
        Method method = RiskAssessmentServiceImpl.class.getDeclaredMethod("evaluate", Long.class, HealthStateVo.class);
        method.setAccessible(true);
        RiskAssessmentResultVo result = (RiskAssessmentResultVo) method.invoke(
                service, Long.valueOf(properties.getProperty("caseId", "-1")), state);
        System.out.println("{" +
                "\"assessmentStatus\":" + json(result.getAssessmentStatus()) + "," +
                "\"riskLevel\":" + json(result.getRiskLevel()) + "," +
                "\"ruleVersion\":" + json(result.getRuleVersion()) + "," +
                "\"missingFields\":" + jsonList(result.getMissingFields()) + "," +
                "\"reasons\":" + jsonList(result.getReasons()) +
                "}");
    }

    private static void runFollowUp(Properties properties) throws Exception {
        HealthEventPayloadVo previous = new HealthEventPayloadVo();
        previous.setAffectedCount(integer(properties, "previous.affectedCount"));
        previous.setDeathCount(integer(properties, "previous.deathCount"));
        previous.setTemperature(decimal(properties, "previous.temperature"));
        previous.setFeedIntakeChange(text(properties, "previous.appetiteChange"));
        previous.setVomiting(bool(properties, "previous.vomiting"));
        previous.setDiarrhea(bool(properties, "previous.diarrhea"));
        previous.setRespiratorySymptoms(bool(properties, "previous.respiratorySymptoms"));
        previous.setNeurologicalSymptoms(bool(properties, "previous.neurologicalSymptoms"));
        previous.setSymptomDuration(text(properties, "previous.duration"));
        previous.setMedication(text(properties, "previous.medicationHistory"));
        previous.setOtherSymptoms(list(properties, "previous.otherSymptoms"));

        HealthStateVo extracted = readState(properties, "extracted.");
        String description = properties.getProperty("description", "");

        HealthFollowUpServiceImpl service = new HealthFollowUpServiceImpl(null, null, null, null, null, null, null);
        Method ensure = HealthFollowUpServiceImpl.class.getDeclaredMethod(
                "ensureRuleCounts", HealthStateVo.class, String.class);
        ensure.setAccessible(true);
        ensure.invoke(service, extracted, description);

        Method merge = HealthFollowUpServiceImpl.class.getDeclaredMethod(
                "merge", HealthEventPayloadVo.class, HealthStateVo.class, String.class);
        merge.setAccessible(true);
        HealthEventPayloadVo merged = (HealthEventPayloadVo) merge.invoke(service, previous, extracted, description);
        System.out.println("{" +
                "\"affectedCount\":" + json(merged.getAffectedCount()) + "," +
                "\"deathCount\":" + json(merged.getDeathCount()) + "," +
                "\"temperature\":" + json(merged.getTemperature()) + "," +
                "\"feedIntakeChange\":" + json(merged.getFeedIntakeChange()) + "," +
                "\"vomiting\":" + json(merged.getVomiting()) + "," +
                "\"medication\":" + json(merged.getMedication()) + "," +
                "\"symptomDuration\":" + json(merged.getSymptomDuration()) + "," +
                "\"diarrhea\":" + json(merged.getDiarrhea()) + "," +
                "\"respiratorySymptoms\":" + json(merged.getRespiratorySymptoms()) + "," +
                "\"neurologicalSymptoms\":" + json(merged.getNeurologicalSymptoms()) + "," +
                "\"otherSymptoms\":" + jsonList(merged.getOtherSymptoms()) + "," +
                "\"affectedCountChange\":" + json(merged.getAffectedCountChange()) + "," +
                "\"deathCountChange\":" + json(merged.getDeathCountChange()) +
                "}");
    }

    private static HealthStateVo readState(Properties p, String prefix) {
        HealthStateVo state = new HealthStateVo();
        state.setAgeStage(text(p, prefix + "ageStage"));
        state.setTotalCount(integer(p, prefix + "totalCount"));
        state.setAffectedCount(integer(p, prefix + "affectedCount"));
        state.setDeathCount(integer(p, prefix + "deathCount"));
        state.setTemperature(decimal(p, prefix + "temperature"));
        state.setAppetiteChange(text(p, prefix + "appetiteChange"));
        state.setDiarrhea(bool(p, prefix + "diarrhea"));
        state.setVomiting(bool(p, prefix + "vomiting"));
        state.setRespiratorySymptoms(bool(p, prefix + "respiratorySymptoms"));
        state.setNeurologicalSymptoms(bool(p, prefix + "neurologicalSymptoms"));
        state.setDuration(text(p, prefix + "duration"));
        state.setMedicationHistory(text(p, prefix + "medicationHistory"));
        state.setOtherSymptoms(list(p, prefix + "otherSymptoms"));
        return state;
    }

    private static String text(Properties p, String key) {
        String value = p.getProperty(key);
        return value == null || value.isBlank() || "null".equalsIgnoreCase(value) ? null : value;
    }

    private static Integer integer(Properties p, String key) {
        String value = text(p, key);
        return value == null ? null : Integer.valueOf(value);
    }

    private static BigDecimal decimal(Properties p, String key) {
        String value = text(p, key);
        return value == null ? null : new BigDecimal(value);
    }

    private static Boolean bool(Properties p, String key) {
        String value = text(p, key);
        if (value == null || "UNKNOWN".equalsIgnoreCase(value)) return null;
        return Boolean.valueOf(value);
    }

    private static List<String> list(Properties p, String key) {
        String value = text(p, key);
        if (value == null) return Collections.emptyList();
        return List.of(value.split("\\|", -1));
    }

    private static String json(Object value) {
        if (value == null) return "null";
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        return "\"" + value.toString()
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "\\r")
                .replace("\n", "\\n") + "\"";
    }

    private static String jsonList(List<?> values) {
        if (values == null) return "[]";
        return "[" + values.stream().map(ExperimentAdapters::json)
                .reduce((left, right) -> left + "," + right).orElse("") + "]";
    }
}
