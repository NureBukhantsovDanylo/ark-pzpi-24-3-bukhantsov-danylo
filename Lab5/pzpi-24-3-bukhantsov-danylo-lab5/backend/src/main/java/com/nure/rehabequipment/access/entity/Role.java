package com.nure.rehabequipment.access.entity;

import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

@Entity
@Table(name = "roles")
public class Role extends Versioned {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", length = 48, nullable = false)
    private String code;

    @Column(name = "name_uk", length = 100, nullable = false)
    private String nameUk;

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getNameUk() {
        return nameUk;
    }

    public void setNameUk(String nameUk) {
        this.nameUk = nameUk;
    }
}
