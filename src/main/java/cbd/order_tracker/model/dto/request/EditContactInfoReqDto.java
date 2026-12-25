package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.ContactInfo;
import lombok.Data;

@Data
public class EditContactInfoReqDto {
    private String fullName;
    private String phoneNumber;
    private String address;
    private String zipCode;
    private String city;

    public ContactInfo toContactInfo() {
        ContactInfo contactInfo = new ContactInfo();
        contactInfo.setFullName(fullName);
        contactInfo.setPhoneNumber(phoneNumber);
        contactInfo.setAddress(address);
        contactInfo.setZipCode(zipCode);
        contactInfo.setCity(city);
        return contactInfo;
    }
}
