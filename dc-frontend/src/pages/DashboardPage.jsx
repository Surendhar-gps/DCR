import '../styles/DashboardPage.css';

function DashboardPage() {
  return (
    <section className="dashboard-welcome" aria-labelledby="dashboard-heading">
      <div className="dashboard-copy">
        <p className="dashboard-eyebrow">A little reminder for today</p>
        <h1 id="dashboard-heading">
          HAVE A NICE DAY
        </h1>
        <p className="dashboard-note">
          Learn, collaborate, and organize your work cleanly in D- Office.
        </p>
      </div>
    </section>
  );
}

export default DashboardPage;
