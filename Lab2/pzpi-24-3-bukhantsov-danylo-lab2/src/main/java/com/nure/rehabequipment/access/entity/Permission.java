package com.nure.rehabequipment.access.entity;

import com.nure.rehabequipment.shared.entity.Versioned;

import jakarta.persistence.*;

@Entity
@Table(name = "permissions")
public class Permission extends Versioned {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", length = 64, nullable = false)
    private String code;

    @Column(name = "name_uk", length = 120, nullable = false)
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
