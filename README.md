# YourHub 360 – Centralized Enterprise Management System

## Problem Statement

Small and medium-sized retail businesses often manage their daily operations using separate tools, spreadsheets, and manual processes. Managing multiple branches, employees, inventory, billing, expenses, and suppliers independently makes it difficult for business owners to maintain accurate records and monitor overall performance.

Business owners also lack a centralized view of their operations, making it challenging to identify low-stock products, track employee productivity, monitor sales performance, and make timely business decisions. These challenges increase operational complexity, create data inconsistencies, and reduce business efficiency.

## Description

YourHub 360 is a centralized, multi-tenant, multi-industry enterprise management platform designed to simplify and automate business operations for small and medium-sized retail businesses.

The platform integrates essential business operations such as branch management, workforce management, inventory tracking, billing, sales, expense management, supplier logistics, and attendance into a single application.

It provides dedicated dashboards for Owners, Admins, and Workers, ensuring that each user can access the functionalities relevant to their responsibilities. Real-time updates help users stay informed about operational activities, while statistical AI-based insights analyze business data to identify trends, detect anomalies, and provide actionable recommendations.

With organization-level data isolation and multi-branch support, YourHub 360 enables businesses across different industries to manage their operations efficiently through one unified platform.

## Key Features

- **Multi-Tenant Business Management:** Supports multiple independent businesses within a centralized platform, ensuring organization-level data isolation.
- **Multi-Branch Management:** Manage multiple business branches, employees, inventory, and operational activities.
- **Role-Based Access Control:** Dedicated access and dashboards for Owners, Admins, and Workers.
- **Dashboard Analytics:** Monitor revenue, expenses, profitability, inventory status, employee performance, and business activities.
- **Inventory Management:** Track stock availability, stock movements, purchases, product details, expiry dates, and low-stock alerts.
- **Billing and Sales Management:** Generate bills, manage sales transactions, automatically update inventory, and track revenue.
- **Workforce Management:** Manage employees, assign tasks, monitor task progress, and track employee productivity.
- **Attendance Management:** Record employee check-in/check-out activities, monitor working hours, and identify late arrivals.
- **Shift Management:** Assign and manage employee shifts with conflict validation.
- **Expense Management:** Record categorized business expenses and analyze expense trends.
- **Supplier and Logistics Management:** Manage suppliers, branch shipments, delivery statuses, and delayed logistics.
- **Real-Time Notifications:** Receive updates regarding tasks, sales, inventory alerts, attendance, deliveries, and operational activities.
- **AI-Based Business Insights:** Analyze sales, inventory, workforce, and expense data to identify trends, potential anomalies, and actionable recommendations.
- **Reports and Analytics:** Generate daily and monthly reports for sales, revenue, expenses, profitability, inventory, attendance, workforce productivity, and logistics.
- **Data Export:** Export reports in CSV format and use browser-based printing for PDF output.

## Technologies Used

- **Frontend:** React.js 18, JavaScript, CSS
- **Backend:** Java 17, Spring Boot 3.1.5
- **Database:** MySQL 8
- **ORM:** Spring Data JPA, Hibernate
- **Security:** Spring Security, JWT Authentication, BCrypt Password Hashing
- **Real-Time Communication:** WebSocket
- **Data Visualization:** Recharts
- **API Communication:** Axios, REST APIs
- **Build Tools:** Maven, npm

## Tools Used

- Visual Studio Code – Frontend development
- IntelliJ IDEA – Backend development
- MySQL Workbench – Database management
- Postman – API testing
- Git and GitHub – Version control and collaboration
- Docker – Application containerization
- Render – Application deployment
- Aiven – Cloud database hosting

## Demo Organizations

The application includes sample organizations representing different retail industries to demonstrate multi-industry business management.

| Organization | Business Category | Location |
|---|---|---|
| Hello World Bakery | Bakery | Chennai |
| Spice Garden | Restaurant | Coimbatore |
| FreshMart | Supermarket | Bengaluru |
| Urban Threads | Textile & Clothing | Chennai |
| Brew & Bean | Cafe | Hyderabad |
| City Electronics | Electronics Retail | Mumbai |
| Green Basket | Grocery Store | Pune |

Each organization has dedicated Owner, Admin, and Worker accounts with organization-specific operational data.

Demo credentials are available in the `DEMO_CREDENTIALS.md` file.

## Team Members

| Name | Roll Number | Role |
|---|---|---|
| Vigneshwaran SP | 7376241CS464 | Developer |
| Shwetha M | 7376242IT302 | Developer |
| Shrinithi S | 7376242IT301 | Developer |
| Sathiyapriya J | 7376242IT290| Developer |
| Ritiga Avinn AA | 7376242IT276 | Developer |
| Nikitha SM | 7376242IT233 | Developer |

## How to Run

### Prerequisites

1. Java 17 or later
2. Maven 3.6 or later
3. Node.js 18 or later
4. MySQL 8 or later
5. Git

### 1. Clone the Repository

```bash
git clone https://github.com/shwe-m31/YourHub_360.git
```

### 2. Configure the Database

Create a MySQL database:

```sql
CREATE DATABASE sems_db;
```

Navigate to the project directory and execute the SQL scripts in the following order:

```bash
mysql -u root -p < database/sems_schema.sql

mysql -u root -p < database/migration_v2.sql

mysql -u root -p < database/migration_v3_multitenant.sql
```

### 3. Configure Environment Variables

Configure the following environment variables for the backend:

```env
DATABASE_URL=jdbc:mysql://localhost:3306/sems_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC

DATABASE_USERNAME=root

DATABASE_PASSWORD=your_database_password

JWT_SECRET=your_secure_jwt_secret

PORT=8080

CORS_ALLOWED_ORIGINS=http://localhost:3000

SEMS_DEMO_SEED=true
```

For frontend API configuration, use:

```env
REACT_APP_API_URL=http://localhost:8080/api
```

### 4. Run the Backend

Open a terminal and execute:

```bash
cd backend

mvn spring-boot:run
```

The backend API will be available at:

```text
http://localhost:8080/api
```

### 5. Run the Frontend

Open another terminal and execute:

```bash
cd frontend

npm install

npm start
```

### 6. Access the Application

Open the following URL in your browser:

```text
http://localhost:3000
```

Use the sample organization credentials provided in `DEMO_CREDENTIALS.md` to explore the application.

**Note:** The demo data seeder automatically creates sample organizations, users, branches, inventory, sales, expenses, attendance, shifts, and other operational records when the backend starts for the first time. Set `SEMS_DEMO_SEED=false` when running in a production environment.

---

**Project:** YourHub 360  
**Category:** Multi-Tenant Enterprise Management System  
**Architecture:** React + Spring Boot + MySQL  
**Target Users:** Small and Medium-Sized Retail Businesses