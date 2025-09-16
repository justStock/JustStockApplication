package net.juststock.trading.domain.user;

import jakarta.persistence.*;
import java.time.ZonedDateTime;

@Entity
@Table(name = "user_profile",
       indexes = { @Index(name = "idx_user_contact", columnList = "contactNumber", unique = true) })
public class UserProfile {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String fullName;

    @Column(nullable = false, unique = true)
    private String contactNumber;

    private int tokenVersion = 0;

    private boolean verified = false;

    private ZonedDateTime createdAt = ZonedDateTime.now();

    // getters/setters...
    public Long getId() { return id; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getContactNumber() { return contactNumber; }
    public void setContactNumber(String contactNumber) { this.contactNumber = contactNumber; }
    public int getTokenVersion() { return tokenVersion; }
    public void setTokenVersion(int tokenVersion) { this.tokenVersion = tokenVersion; }
    public boolean isVerified() { return verified; }
    public void setVerified(boolean verified) { this.verified = verified; }
    public ZonedDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(ZonedDateTime createdAt) { this.createdAt = createdAt; }
}
