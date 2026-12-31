import com.niamniam.kbjy.scanner.LabelParser;
import com.niamniam.kbjy.scanner.LabelConsensusKt;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

// Run in source-file mode against the compiled debug classes, without copying parser logic.
class ParseLabels {
    public static void main(String[] args) throws Exception {
        for (String engine : args) {
            var dir = Path.of(".android/075/ocr");
            try (var out = Files.newBufferedWriter(dir.resolve(engine + "-parsed.tsv"))) {
                for (String line : Files.readAllLines(dir.resolve(engine + ".tsv"))) {
                    var fields = line.split("\t", -1);
                    var text = new String(Base64.getDecoder().decode(fields[3]), StandardCharsets.UTF_8);
                    var parsed = LabelParser.INSTANCE.parse(text);
                    var safe = LabelConsensusKt.safeForAutofill(parsed);
                    out.write(String.format("%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s%n",
                        fields[0], fields[1], fields[2], safe.getBasis(), safe.getCalories(),
                        safe.getProtein(), safe.getFat(), safe.getCarbs()));
                }
            }
        }
    }
}
