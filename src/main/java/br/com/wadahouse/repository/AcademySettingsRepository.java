package br.com.wadahouse.repository;

import br.com.wadahouse.model.AcademyData;
import jakarta.annotation.PostConstruct;
import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class AcademySettingsRepository {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public AcademySettingsRepository(JdbcTemplate jdbc, PlatformTransactionManager manager) {
        this.jdbc=jdbc;transactions=new TransactionTemplate(manager);
    }

    @PostConstruct void initialize() {
        transactions.executeWithoutResult(tx->{
            jdbc.execute("""
                CREATE TABLE IF NOT EXISTS academy_settings (
                  id INTEGER PRIMARY KEY CHECK(id=1),
                  name TEXT NOT NULL DEFAULT '', trade_name TEXT NOT NULL DEFAULT '',
                  legal_name TEXT NOT NULL DEFAULT '', cnpj TEXT NOT NULL DEFAULT '',
                  founded_on TEXT NOT NULL DEFAULT '', responsible TEXT NOT NULL DEFAULT '',
                  postal_code TEXT NOT NULL DEFAULT '', street TEXT NOT NULL DEFAULT '',
                  house_number TEXT NOT NULL DEFAULT '', complement TEXT NOT NULL DEFAULT '',
                  neighborhood TEXT NOT NULL DEFAULT '', city TEXT NOT NULL DEFAULT '', state TEXT NOT NULL DEFAULT '',
                  phone TEXT NOT NULL DEFAULT '', whatsapp TEXT NOT NULL DEFAULT '', email TEXT NOT NULL DEFAULT '',
                  website TEXT NOT NULL DEFAULT '', instagram TEXT NOT NULL DEFAULT '',
                  opens_at TEXT NOT NULL DEFAULT '', closes_at TEXT NOT NULL DEFAULT '',
                  attendance_target TEXT NOT NULL DEFAULT '', operating_days TEXT NOT NULL DEFAULT '',
                  logo BLOB, revision INTEGER NOT NULL DEFAULT 0, updated_at TEXT)
                """);
            jdbc.execute("CREATE TABLE IF NOT EXISTS attendance_automation_settings(id INTEGER PRIMARY KEY CHECK(id=1), tolerance INTEGER NOT NULL CHECK(tolerance BETWEEN 1 AND 100))");
            jdbc.update("INSERT INTO attendance_automation_settings VALUES(1,50) ON CONFLICT DO NOTHING");
            jdbc.execute("CREATE TABLE IF NOT EXISTS sound_settings(id INTEGER PRIMARY KEY CHECK(id=1), enabled INTEGER NOT NULL DEFAULT 1 CHECK(enabled IN (0,1)), volume INTEGER NOT NULL DEFAULT 50 CHECK(volume BETWEEN 0 AND 100))");
            jdbc.update("INSERT INTO sound_settings(id) VALUES(1) ON CONFLICT DO NOTHING");
            jdbc.execute("CREATE TABLE IF NOT EXISTS biometric_enrollment_settings(id INTEGER PRIMARY KEY CHECK(id=1), strategy TEXT NOT NULL CHECK(strategy IN ('MANAGED','CONVENTIONAL')))");
            jdbc.update("INSERT INTO biometric_enrollment_settings VALUES(1,'MANAGED') ON CONFLICT DO NOTHING");
            jdbc.update("INSERT INTO academy_settings(id) VALUES(1) ON CONFLICT(id) DO NOTHING");
        });
    }

    public record Snapshot(AcademyData data, byte[] logo, long revision, String updatedAt,int collectionTolerance,br.com.wadahouse.model.SoundPreferences sound,br.com.wadahouse.model.EnrollmentStrategy enrollmentStrategy) {
        public Snapshot(AcademyData d,byte[] l,long r,String at,int t,br.com.wadahouse.model.SoundPreferences s){this(d,l,r,at,t,s,br.com.wadahouse.model.EnrollmentStrategy.MANAGED);}
        public Snapshot(AcademyData data,byte[] logo,long revision,String updatedAt,int tolerance){this(data,logo,revision,updatedAt,tolerance,br.com.wadahouse.model.SoundPreferences.DEFAULT);}
        public Snapshot(AcademyData data,byte[] logo,long revision,String updatedAt){this(data,logo,revision,updatedAt,50);}
        public Snapshot { logo=logo==null?null:logo.clone(); }
        @Override public byte[] logo(){return logo==null?null:logo.clone();}
    }

    public br.com.wadahouse.model.AcademyLogo applicationLogo(){
        return jdbc.queryForObject("SELECT logo,revision FROM academy_settings WHERE id=1",(r,n)->new br.com.wadahouse.model.AcademyLogo(r.getBytes("logo"),r.getLong("revision")));
    }
    public Snapshot read() {
        return jdbc.queryForObject("SELECT a.*,s.tolerance,b.enabled,b.volume,e.strategy FROM academy_settings a JOIN attendance_automation_settings s ON s.id=a.id JOIN sound_settings b ON b.id=a.id JOIN biometric_enrollment_settings e ON e.id=a.id WHERE a.id=1",(r,n)->
            new Snapshot(new AcademyData(r.getString("name"),r.getString("trade_name"),r.getString("legal_name"),
                r.getString("cnpj"),r.getString("founded_on"),r.getString("responsible"),r.getString("postal_code"),
                r.getString("street"),r.getString("house_number"),r.getString("complement"),r.getString("neighborhood"),
                r.getString("city"),r.getString("state"),r.getString("phone"),r.getString("whatsapp"),r.getString("email"),
                r.getString("website"),r.getString("instagram"),r.getString("opens_at"),r.getString("closes_at"),
                r.getString("attendance_target"),Arrays.stream(r.getString("operating_days").split(","))
                    .filter(s->!s.isBlank()).map(DayOfWeek::valueOf).collect(Collectors.toSet())),
                r.getBytes("logo"),r.getLong("revision"),r.getString("updated_at"),r.getInt("tolerance"),new br.com.wadahouse.model.SoundPreferences(r.getBoolean("enabled"),r.getInt("volume")),br.com.wadahouse.model.EnrollmentStrategy.valueOf(r.getString("strategy"))));
    }

    public br.com.wadahouse.model.EnrollmentStrategy enrollmentStrategy(){return jdbc.queryForObject("SELECT strategy FROM biometric_enrollment_settings WHERE id=1",(r,n)->br.com.wadahouse.model.EnrollmentStrategy.valueOf(r.getString(1)));}
    public void updateEnrollmentStrategy(br.com.wadahouse.model.EnrollmentStrategy value){jdbc.update("UPDATE biometric_enrollment_settings SET strategy=? WHERE id=1",value.name());}

    public void updateSound(br.com.wadahouse.model.SoundPreferences sound){jdbc.update("UPDATE sound_settings SET enabled=?,volume=? WHERE id=1",sound.enabled(),sound.volume());}

    public void updateTolerance(int value){jdbc.update("UPDATE attendance_automation_settings SET tolerance=? WHERE id=1",value);}

    public boolean update(long revision, AcademyData d, byte[] logo) {
        return jdbc.update("""
            UPDATE academy_settings SET name=?,trade_name=?,legal_name=?,cnpj=?,founded_on=?,responsible=?,
              postal_code=?,street=?,house_number=?,complement=?,neighborhood=?,city=?,state=?,phone=?,whatsapp=?,
              email=?,website=?,instagram=?,opens_at=?,closes_at=?,attendance_target=?,operating_days=?,logo=?,
              revision=revision+1,updated_at=strftime('%Y-%m-%dT%H:%M:%fZ','now') WHERE id=1 AND revision=?
            """,d.name(),d.tradeName(),d.legalName(),d.cnpj(),d.foundedOn(),d.responsible(),d.postalCode(),d.street(),
            d.number(),d.complement(),d.neighborhood(),d.city(),d.state(),d.phone(),d.whatsapp(),d.email(),d.website(),
            d.instagram(),d.opensAt(),d.closesAt(),d.attendanceTarget(),
            d.days().stream().sorted().map(DayOfWeek::name).collect(Collectors.joining(",")),logo,revision)==1;
    }
}
