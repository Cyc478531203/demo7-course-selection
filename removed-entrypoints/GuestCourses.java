package cn.edu.demo7;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.LinkedHashSet;
import java.util.Set;

/** 每门暂选课对应一个 Cookie，分开修改不同课程时互不覆盖。 */
final class GuestCourses {
    private static final String PREFIX = "DEMO7_DRAFT_";
    private static final int MAX_AGE_SECONDS = 7 * 24 * 60 * 60;

    private GuestCourses() {}

    static Set<String> read(HttpServletRequest request) {
        Set<String> courseIds = new LinkedHashSet<>();
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return courseIds;
        for (Cookie cookie : cookies) {
            if (!cookie.getName().startsWith(PREFIX) || !"1".equals(cookie.getValue())) continue;
            String courseId = cookie.getName().substring(PREFIX.length());
            if (courseId.matches("[A-Z0-9]{1,20}")) courseIds.add(courseId);
        }
        return courseIds;
    }

    static void write(HttpServletRequest request, HttpServletResponse response,
                      String courseId, boolean selected) {
        Cookie cookie = new Cookie(PREFIX + courseId, selected ? "1" : "");
        String contextPath = request.getContextPath();
        cookie.setPath(contextPath.isEmpty() ? "/" : contextPath);
        cookie.setHttpOnly(true);
        cookie.setSecure(request.isSecure());
        cookie.setAttribute("SameSite", "Lax");
        cookie.setMaxAge(selected ? MAX_AGE_SECONDS : 0);
        response.addCookie(cookie);
    }
}
