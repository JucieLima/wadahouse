package br.com.wadahouse.repository;

import br.com.wadahouse.model.AccountData;
import jakarta.annotation.PostConstruct;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Extensão aditiva do cadastro: textos legados permanecem intactos na migração. */
@Repository
public class AccountProfileRepository {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    public AccountProfileRepository(JdbcTemplate jdbc, UserRepository prerequisite, PlatformTransactionManager manager) {
        this.jdbc=jdbc; transactions=new TransactionTemplate(manager);
    }
    @PostConstruct void initialize() {
        transactions.executeWithoutResult(tx -> {
            var columns=jdbc.query("PRAGMA table_info(app_user)",(rs,n)->rs.getString("name"));
            if(!columns.contains("profile_revision")) jdbc.execute("ALTER TABLE app_user ADD COLUMN profile_revision INTEGER NOT NULL DEFAULT 0");
            if(!columns.contains("profile_updated_at")) jdbc.execute("ALTER TABLE app_user ADD COLUMN profile_updated_at TEXT");
            jdbc.execute("""
                CREATE TABLE IF NOT EXISTS account_details (
                  user_id INTEGER PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
                  postal_code TEXT NOT NULL DEFAULT '', street TEXT NOT NULL DEFAULT '',
                  house_number TEXT NOT NULL DEFAULT '', complement TEXT NOT NULL DEFAULT '',
                  neighborhood TEXT NOT NULL DEFAULT '', city TEXT NOT NULL DEFAULT '', state TEXT NOT NULL DEFAULT '',
                  emergency_name TEXT NOT NULL DEFAULT '', emergency_phone TEXT NOT NULL DEFAULT '')
                """);
            jdbc.execute("CREATE TABLE IF NOT EXISTS account_photo (user_id INTEGER PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE, image BLOB NOT NULL, revision INTEGER NOT NULL)");
            jdbc.execute("""
                CREATE TRIGGER IF NOT EXISTS account_profile_revision
                AFTER UPDATE OF name,email,phone,address,birth_date,weight_kg,emergency_contact ON app_user
                BEGIN UPDATE app_user SET profile_revision=OLD.profile_revision+1,
                  profile_updated_at=strftime('%Y-%m-%dT%H:%M:%fZ','now') WHERE id=NEW.id; END
                """);
        });
    }
    public record Row(AccountData data, long revision, String updatedAt) { }
    public Row read(long userId) {
        return jdbc.queryForObject("""
            SELECT u.*, CASE WHEN u.role='STUDENT' THEN COALESCE(s.full_name,u.name) ELSE u.name END AS effective_name,
              d.postal_code,d.street,d.house_number,d.complement,d.neighborhood,d.city,d.state,
              d.emergency_name,d.emergency_phone FROM app_user u LEFT JOIN account_details d ON d.user_id=u.id
              LEFT JOIN student s ON s.id=u.student_id WHERE u.id=?
            """, (rs,n)->new Row(new AccountData(rs.getString("effective_name"),rs.getString("email"),rs.getString("phone"),rs.getString("birth_date"),
                value(rs.getString("postal_code")),value(rs.getString("street")),value(rs.getString("house_number")),value(rs.getString("complement")),
                value(rs.getString("neighborhood")),value(rs.getString("city")),value(rs.getString("state")),
                rs.getDouble("weight_kg")==0?"":java.math.BigDecimal.valueOf(rs.getDouble("weight_kg")).stripTrailingZeros().toPlainString(),
                value(rs.getString("emergency_name")),value(rs.getString("emergency_phone"))),rs.getLong("profile_revision"),rs.getString("profile_updated_at")),userId);
    }
    public record Photo(byte[] bytes, long revision) {
        public Photo { bytes=bytes==null?null:bytes.clone(); }
        @Override public byte[] bytes(){return bytes==null?null:bytes.clone();}
    }
    public Photo photo(long userId) {
        return jdbc.query("SELECT image,revision FROM account_photo WHERE user_id=?",
            (rs,n)->new Photo(rs.getBytes(1),rs.getLong(2)),userId).stream().findFirst().orElse(new Photo(null,0));
    }
    public boolean savePhoto(long userId,long revision,byte[] image) {
        if(revision>0)return jdbc.update("UPDATE account_photo SET image=?,revision=revision+1 WHERE user_id=? AND revision=?",image,userId,revision)==1;
        return jdbc.update("""
            INSERT INTO account_photo(user_id,image,revision) SELECT ?,?,1 WHERE ?=0
            ON CONFLICT(user_id) DO NOTHING
            """,userId,image,revision)==1;
    }
    private static String value(String s) { return s==null?"":s; }
    public boolean update(long userId,long revision,AccountData d,String address,String emergency) {
        int count=jdbc.update("""
            UPDATE app_user SET name=?,email=?,phone=?,birth_date=?,weight_kg=?,address=?,emergency_contact=?
            WHERE id=? AND profile_revision=? AND active=1
            """, d.name(),d.email(),d.phone(),d.birthDate(),d.weight().isEmpty()?0:Double.parseDouble(d.weight()),address,emergency,userId,revision);
        if(count!=1) return false;
        jdbc.update("""
            INSERT INTO account_details (user_id,postal_code,street,house_number,complement,neighborhood,city,state,emergency_name,emergency_phone)
            VALUES (?,?,?,?,?,?,?,?,?,?) ON CONFLICT(user_id) DO UPDATE SET postal_code=excluded.postal_code,
            street=excluded.street,house_number=excluded.house_number,complement=excluded.complement,
            neighborhood=excluded.neighborhood,city=excluded.city,state=excluded.state,
            emergency_name=excluded.emergency_name,emergency_phone=excluded.emergency_phone
            """,userId,d.postalCode(),d.street(),d.number(),d.complement(),d.neighborhood(),d.city(),d.state(),d.emergencyName(),d.emergencyPhone());
        return true;
    }
}
