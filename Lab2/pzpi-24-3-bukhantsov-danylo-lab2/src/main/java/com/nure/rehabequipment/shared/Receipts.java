package com.nure.rehabequipment.shared;

import com.nure.rehabequipment.access.service.Secrets;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import java.security.MessageDigest;
import java.util.*;

@Component
public class Receipts {
    private final JdbcClient db;
    private final JsonMapper json;

    public Receipts(JdbcClient db, JsonMapper json) {
        this.db = db;
        this.json = json;
    }

    public byte[] digest(Object body) {
        return Secrets.digest(json.writeValueAsString(body));
    }

    public boolean reserve(
            String kind,
            UUID id,
            String source,
            Object body,
            java.util.function.BooleanSupplier legacyMatches) {
        byte[] digest = digest(body);
        if (db.sql(
                                "insert into ingestion_receipts(kind,id,source,digest) values (?,?,?,?) on conflict do nothing")
                        .param(kind)
                        .param(id)
                        .param(source)
                        .param(digest)
                        .update()
                == 1) return true;
        record Receipt(String source, byte[] digest, boolean gone) {}
        var previous =
                db.sql(
                                "select source,digest,deleted from ingestion_receipts where kind=? and id=? for update")
                        .param(kind)
                        .param(id)
                        .query(
                                (rs, n) ->
                                        new Receipt(
                                                rs.getString(1), rs.getBytes(2), rs.getBoolean(3)))
                        .single();
        if (!previous.source().equals(source)) throw collision();
        if (previous.gone())
            throw new ApiException(
                    HttpStatus.GONE,
                    "deleted_submission",
                    "This identifier was administratively deleted.");
        if (previous.digest() == null) {
            if (!legacyMatches.getAsBoolean()) throw collision();
            db.sql("update ingestion_receipts set digest=? where kind=? and id=?")
                    .param(digest)
                    .param(kind)
                    .param(id)
                    .update();
        } else if (!MessageDigest.isEqual(previous.digest(), digest)) throw collision();
        return false;
    }

    private ApiException collision() {
        return ApiException.conflict(
                "identifier_reused", "The identifier belongs to a different submission.");
    }
}
