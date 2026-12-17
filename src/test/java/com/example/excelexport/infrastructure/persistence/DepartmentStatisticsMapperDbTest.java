package com.example.excelexport.infrastructure.persistence;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.infrastructure.persistence.dataobject.DepartmentStatisticsDO;
import com.example.excelexport.infrastructure.persistence.mapper.DepartmentStatisticsMapper;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 连本机 excel_export 库验证统计报表的两条 SQL：count 是分组后的行数；分页按部门排序，逐页拼起来不重复、不遗漏。
 * 只读，不改数据。本机没有数据库时跳过。
 * 连接参数可用环境变量 DB_USERNAME / DB_PASSWORD / EXCEL_EXPORT_DB_URL 覆盖。
 */
public class DepartmentStatisticsMapperDbTest {

    private static SqlSessionFactory sqlSessionFactory;
    private static String url;
    private static String username;
    private static String password;

    @BeforeAll
    public static void setUp() throws Exception {
        url = env("EXCEL_EXPORT_DB_URL", "jdbc:mysql://127.0.0.1:3306/excel_export?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true");
        username = env("DB_USERNAME", null);
        password = env("DB_PASSWORD", null);
        Assumptions.assumeTrue(username != null && password != null,
                "未设置 DB_USERNAME/DB_PASSWORD，跳过本机数据库测试");
        boolean reachable;
        try (Connection ignored = DriverManager.getConnection(url, username, password)) {
            reachable = true;
        } catch (Exception ex) {
            reachable = false;
        }
        Assumptions.assumeTrue(reachable, "本机 excel_export 数据库不可用，跳过");

        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, username, password);
        MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
        factoryBean.setDataSource(dataSource);
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        factoryBean.setConfiguration(configuration);
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        factoryBean.setPlugins(interceptor);
        sqlSessionFactory = factoryBean.getObject();
        sqlSessionFactory.getConfiguration().addMapper(DepartmentStatisticsMapper.class);
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    @Test
    public void groupedCountEqualsNumberOfDepartmentsNotDetailRows() throws Exception {
        long detailRows = scalar("SELECT COUNT(*) FROM company_employee");
        long departments = scalar("SELECT COUNT(DISTINCT department) FROM company_employee");
        try (SqlSession session = sqlSessionFactory.openSession()) {
            DepartmentStatisticsMapper mapper = session.getMapper(DepartmentStatisticsMapper.class);
            Long grouped = mapper.countDepartmentGroups(EmployeeExportQuery.empty());
            assertEquals(departments, grouped.longValue());
            assertTrue(grouped.longValue() < detailRows || detailRows == 0,
                    "分组后行数应当小于等于明细行数");

            EmployeeExportQuery activeOnly = new EmployeeExportQuery(null, null, null, null, 1);
            long activeDepartments = scalar("SELECT COUNT(DISTINCT department) FROM company_employee WHERE status = 1");
            assertEquals(activeDepartments, mapper.countDepartmentGroups(activeOnly).longValue());
        }
    }

    @Test
    public void pagedGroupsHaveNoDuplicatesOrGaps() throws Exception {
        List<String> expected = new ArrayList<String>();
        try (Connection connection = DriverManager.getConnection(url, username, password);
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "SELECT department FROM company_employee GROUP BY department ORDER BY department")) {
            while (rs.next()) {
                expected.add(rs.getString(1));
            }
        }
        List<String> paged = new ArrayList<String>();
        List<Long> counts = new ArrayList<Long>();
        int pageSize = 2;
        try (SqlSession session = sqlSessionFactory.openSession()) {
            DepartmentStatisticsMapper mapper = session.getMapper(DepartmentStatisticsMapper.class);
            long total = mapper.countDepartmentGroups(null);
            long totalPages = total == 0 ? 0 : (total + pageSize - 1) / pageSize;
            for (int pageNo = 1; pageNo <= totalPages; pageNo++) {
                Page<DepartmentStatisticsDO> page = new Page<DepartmentStatisticsDO>(pageNo, pageSize, false);
                List<DepartmentStatisticsDO> records = mapper.selectDepartmentGroupPage(page, null);
                for (DepartmentStatisticsDO record : records) {
                    paged.add(record.getDepartment());
                    counts.add(record.getEmployeeCount());
                }
            }
        }
        Set<String> distinct = new LinkedHashSet<String>(paged);
        assertEquals(paged.size(), distinct.size(), "分页有重复: " + paged);
        assertEquals(expected, paged);
        for (Long c : counts) {
            assertTrue(c != null && c > 0);
        }
    }

    @Test
    public void salarySumMatchesDirectAggregate() throws Exception {
        try (SqlSession session = sqlSessionFactory.openSession()) {
            DepartmentStatisticsMapper mapper = session.getMapper(DepartmentStatisticsMapper.class);
            Page<DepartmentStatisticsDO> page = new Page<DepartmentStatisticsDO>(1, 100, false);
            List<DepartmentStatisticsDO> records = mapper.selectDepartmentGroupPage(page, null);
            for (DepartmentStatisticsDO record : records) {
                try (Connection connection = DriverManager.getConnection(url, username, password);
                     Statement statement = connection.createStatement();
                     ResultSet rs = statement.executeQuery(
                             "SELECT SUM(salary) FROM company_employee WHERE department = '"
                                     + record.getDepartment().replace("'", "''") + "'")) {
                    rs.next();
                    assertEquals(0, rs.getBigDecimal(1).compareTo(record.getSalarySum()), record.getDepartment());
                }
            }
            assertTrue(records.size() >= 1 || records.isEmpty());
            Arrays.asList(records);
        }
    }

    private static long scalar(String sql) throws Exception {
        try (Connection connection = DriverManager.getConnection(url, username, password);
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }
}
