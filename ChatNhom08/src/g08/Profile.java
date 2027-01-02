package g08;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;

/** Thông tin người dùng khi đăng ký. Client và Server dùng chung một bộ quy tắc kiểm tra. */
final class Profile {
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);
    final String fullName, email, phone, birthday; // phone và birthday được để trống

    Profile(String fullName, String email, String phone, String birthday) {
        this.fullName = tidy(fullName);
        this.email = tidy(email);
        this.phone = tidy(phone).replaceAll("[ .-]", "");
        this.birthday = tidy(birthday);
    }
    private static String tidy(String s) { return s.replaceAll("\\p{Cntrl}", " ").trim(); }

    /** Trả về lỗi đầu tiên, hoặc null nếu hợp lệ. */
    String error() {
        if (!fullName.matches("[\\p{L}\\p{M} .'-]{2,50}")) return "Họ tên gồm 2-50 chữ cái";
        if (email.length() > 100 || !email.matches("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+"))
            return "Email không hợp lệ, ví dụ: ten@gmail.com";
        if (!phone.isEmpty() && !phone.matches("(0|\\+84)[0-9]{9}"))
            return "Số điện thoại gồm 10 số, bắt đầu bằng 0";
        if (!birthday.isEmpty()) {
            try {
                LocalDate d = LocalDate.parse(birthday, DATE);
                if (d.getYear() < 1900 || d.isAfter(LocalDate.now())) return "Ngày sinh không hợp lệ";
            } catch (DateTimeException e) {
                return "Ngày sinh phải có dạng ngày/tháng/năm, ví dụ 05/09/2005";
            }
        }
        return null;
    }

    /** Bốn trường cách nhau bằng TAB, dùng cho cả lệnh REGISTER và tệp profiles.txt. */
    String fields() { return String.join("\t", fullName, email, phone, birthday); }
}
