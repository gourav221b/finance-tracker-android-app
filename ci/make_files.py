# Made-up statements for the emulator run
import xlwt, datetime, sys
from reportlab.lib.pagesizes import A4
from reportlab.pdfgen import canvas
today=datetime.date.today(); d=lambda n:(today-datetime.timedelta(days=n))
wb=xlwt.Workbook(); s=wb.add_sheet("Statement"); s.write(0,0,"HDFC BANK Ltd."); s.write(1,0,"Account No : 50100012341234")
for i,h in enumerate(["Date","Narration","Chq./Ref.No.","Value Dt","Withdrawal Amt.","Deposit Amt.","Closing Balance"]): s.write(4,i,h)
rows=[(9,"UPI-SWIGGY-SWIGGY@YBL-YESB0000001-900000000009-ORDER","0000900000000009",436.0,None),(8,"POS 512967XXXXXX1234 CROMA KOLKATA","0",3499.0,None),(7,"UPI-ANITA ROY-ANITA@OKAXIS-UTIB0000001-911111111111-LUNCH","0000911111111111",None,600.0)]
bal=52000.0
for r,(n,t,ref,o,i) in enumerate(rows):
    bal+= (i or 0)-(o or 0)
    for c,v in enumerate([d(n).strftime("%d/%m/%y"),t,ref,d(n).strftime("%d/%m/%y"),o,i,bal]):
        if v is not None: s.write(6+r,c,v)
wb.save("ci/statement.xls")
def pdf(name,pw):
    c=canvas.Canvas(name,pagesize=A4,encrypt=pw); c.setFont("Helvetica",9); y=800
    c.drawString(40,y,"ICICI Bank  Account Number : 000401565678"); y-=30
    for x,h in zip((40,110,380,450,520),("Date","Particulars","Withdrawals","Deposits","Balance")): c.drawString(x,y,h)
    y-=16; c.drawString(110,y,"Opening Balance"); c.drawRightString(560,y,"20,000.00"); bal=20000.0
    for n,t,o,i in [(12,"UPI/922222222222/Dinner/zomato@paytm/Paytm",845.5,None),(11,"NEFT/N3411/ACME CORP/SALARY",None,42000.0),(10,"BIL/ONL/933333333333/CESC LIMITED",1890.0,None)]:
        y-=16; bal+=(i or 0)-(o or 0); c.drawString(40,y,d(n).strftime("%d-%m-%Y")); c.drawString(110,y,t)
        if o: c.drawRightString(430,y,f"{o:,.2f}")
        if i: c.drawRightString(500,y,f"{i:,.2f}")
        c.drawRightString(560,y,f"{bal:,.2f}")
    c.save()
pdf("ci/locked.pdf","gour1234")
