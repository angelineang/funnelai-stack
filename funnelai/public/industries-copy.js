(function () {
  var aliases = {
    restaurants: "fnb",
    restaurant: "fnb",
    "f-and-b": "fnb",
    retail: "ecommerce",
    "e-commerce": "ecommerce",
    dental: "healthcare",
    clinic: "healthcare",
    clinics: "healthcare",
    tuition: "education",
    property: "realestate",
    "real-estate": "realestate",
    legal: "law",
    marketing: "advertising",
    wellness: "beauty",
    auto: "automotive",
    car: "automotive",
    tech: "technology",
    services: "professional"
  };

  var industries = [
    {
      id: "healthcare",
      name: { en: "Healthcare / Dental", ms: "Penjagaan kesihatan / Pergigian", zh: "医疗 / 牙科" },
      slots: ["10:00", "11:30", "14:00", "15:30"],
      en: {
        h1: "A front desk that stays with the clinic",
        lede: "Hours, prices and appointment requests come from the notes you upload. A clinical question is handed to your staff.",
        inn: "Can I book a consultation this Friday?",
        out: "Friday 14:00 is free on your calendar. I can pass that request to the clinic.",
        qIn: "What time do you close?",
        qOut: "Closing time comes from the hours in your notes. I will not guess.",
        slotLead: "Choose a consultation time. A free slot on your calendar is confirmed.",
        picked: "{time} is booked. Your clinic has the record.",
        hands: ["Contact record", "Appointment request", "Clinical question for staff"],
        caution: "Antcore does not diagnose, prescribe, or replace a clinician."
      },
      ms: {
        h1: "Kaunter depan yang kekal bersama klinik",
        lede: "Waktu operasi, harga dan permintaan temujanji datang dari nota yang anda muat naik. Soalan klinikal diserahkan kepada kakitangan anda.",
        inn: "Boleh saya tempah konsultasi Jumaat ini?",
        out: "Jumaat 14:00 kosong pada kalendar anda. Saya boleh hantar permintaan itu kepada klinik.",
        qIn: "Pukul berapa anda tutup?",
        qOut: "Waktu tutup datang dari nota anda. Saya tidak akan meneka.",
        slotLead: "Pilih masa konsultasi. Slot kosong pada kalendar anda disahkan.",
        picked: "{time} ditempah. Klinik anda ada rekodnya.",
        hands: ["Rekod pelanggan", "Permintaan temujanji", "Soalan klinikal untuk kakitangan"],
        caution: "Antcore tidak mendiagnosis, tidak memberi preskripsi, dan tidak menggantikan doktor."
      },
      zh: {
        h1: "一直留在诊所里的前台",
        lede: "营业时间、价格和预约请求都来自您上传的资料。临床问题会交给您的工作人员。",
        inn: "这个星期五可以预约看诊吗？",
        out: "您的日历上，周五 14:00 是空的。我可以把这个请求交给诊所。",
        qIn: "你们几点关门？",
        qOut: "关门时间来自您的资料。我不会猜。",
        slotLead: "选择一个看诊时间。日历上的空档会确认下来。",
        picked: "{time} 已预约。诊所有这条记录。",
        hands: ["客户记录", "预约请求", "交给医护人员的临床问题"],
        caution: "Antcore 不做诊断、不开药，也不代替医生。"
      }
    },
    {
      id: "fnb",
      name: { en: "F&B / Restaurant", ms: "F&B / Restoran", zh: "餐饮" },
      slots: ["12:00", "13:30", "19:00", "19:30"],
      en: {
        h1: "The host that answers before the rush",
        lede: "Menu, hours and table requests come from what you uploaded and from your booking calendar.",
        inn: "A table for four tonight?",
        out: "19:30 is free. I can send that table request to your team.",
        qIn: "Do you have outdoor seats?",
        qOut: "I can only say what your notes list. I will not invent a table.",
        slotLead: "Choose a table time. Your team still confirms it.",
        picked: "Table request for {time} is with your team.",
        hands: ["Reservation request", "Menu question", "Front of house"],
        caution: "A free slot is a request. Antcore does not promise a table that is not on your calendar.",
        journeyTitle: "The guest journey, connected.",
        journey: [
          { k: "search", h: "Discover", p: "Find your restaurant on chat channels." },
          { k: "chat", h: "Ask", p: "Send enquiries and get answers." },
          { k: "cal", h: "Reserve", p: "Book a table in chat." },
          { k: "dine", h: "Visit", p: "Enjoy a great dining experience." },
          { k: "back", h: "Return", p: "Stay in touch with campaigns and loyalty." }
        ]
      },
      ms: {
        h1: "Hos yang menjawab sebelum waktu sibuk",
        lede: "Menu, waktu operasi dan permintaan meja datang dari apa yang anda muat naik dan dari kalendar tempahan anda.",
        inn: "Meja untuk empat orang malam ini?",
        out: "19:30 kosong. Saya boleh hantar permintaan meja itu kepada pasukan anda.",
        qIn: "Ada tempat duduk di luar?",
        qOut: "Saya hanya boleh cakap apa yang ada dalam nota anda. Saya tidak akan reka meja.",
        slotLead: "Pilih masa meja. Pasukan anda masih mengesahkannya.",
        picked: "Permintaan meja untuk {time} ada pada pasukan anda.",
        hands: ["Permintaan tempahan", "Soalan menu", "Kaunter depan"],
        caution: "Slot kosong ialah permintaan. Antcore tidak menjanjikan meja yang tiada pada kalendar anda.",
        journeyTitle: "Perjalanan tetamu, bersambung.",
        journey: [
          { k: "search", h: "Temui", p: "Temui restoran anda di saluran sembang." },
          { k: "chat", h: "Tanya", p: "Hantar pertanyaan dan dapatkan jawapan." },
          { k: "cal", h: "Tempah", p: "Tempah meja dalam sembang." },
          { k: "dine", h: "Lawat", p: "Nikmati hidangan di restoran." },
          { k: "back", h: "Kembali", p: "Kekal berhubung melalui kempen dan kesetiaan." }
        ]
      },
      zh: {
        h1: "高峰前就先回答的前台",
        lede: "菜单、营业时间和订位请求来自您上传的资料，以及您自己的预约日历。",
        inn: "今晚四人一桌可以吗？",
        out: "19:30 是空的。我可以把这个订位请求交给您的团队。",
        qIn: "有户外座位吗？",
        qOut: "我只能说您资料里写的。我不会编一张桌子。",
        slotLead: "选择一个订位时间。仍由您的团队确认。",
        picked: "{time} 的订位请求已交给您的团队。",
        hands: ["订位请求", "菜单问题", "前台"],
        caution: "空档只是请求。日历上没有的桌子，Antcore 不会答应。",
        journeyTitle: "客人旅程，连在一起。",
        journey: [
          { k: "search", h: "发现", p: "在聊天渠道找到您的餐厅。" },
          { k: "chat", h: "询问", p: "发出问题并得到回答。" },
          { k: "cal", h: "订位", p: "在对话里订一张桌子。" },
          { k: "dine", h: "到店", p: "享受一顿好的用餐。" },
          { k: "back", h: "再来", p: "用活动和会员保持联系。" }
        ]
      }
    },
    {
      id: "ecommerce",
      name: { en: "E-commerce", ms: "E-dagang", zh: "电商" },
      slots: ["11:00", "13:00", "16:00", "18:00"],
      en: {
        h1: "Catalogue answers for a retail shop",
        lede: "Product questions use the catalogue you uploaded. A live order or a stock check goes to your team unless that fact is already in your notes.",
        inn: "Is the blue size M still available?",
        out: "I can only confirm what your catalogue says. Your team can check a live order.",
        qIn: "When will my order arrive?",
        qOut: "Delivery updates stay with your team unless the status is already in the customer record.",
        slotLead: "Choose a collection time, if you take collections on the booking calendar.",
        picked: "Collection request for {time} is with your team.",
        hands: ["Product question", "Collection request", "Order handed to staff"],
        caution: "Antcore does not invent stock, a courier status, or a discount."
      },
      ms: {
        h1: "Jawapan katalog untuk kedai runcit",
        lede: "Soalan produk menggunakan katalog yang anda muat naik. Pesanan semasa atau semakan stok pergi kepada pasukan anda, kecuali fakta itu sudah ada dalam nota anda.",
        inn: "Saiz M warna biru masih ada?",
        out: "Saya hanya boleh sahkan apa yang katalog anda kata. Pasukan anda boleh semak pesanan semasa.",
        qIn: "Bila pesanan saya sampai?",
        qOut: "Kemas kini penghantaran kekal dengan pasukan anda, kecuali status itu sudah ada pada rekod pelanggan.",
        slotLead: "Pilih masa ambil sendiri, jika anda terima pengambilan pada kalendar tempahan.",
        picked: "Permintaan ambil sendiri untuk {time} ada pada pasukan anda.",
        hands: ["Soalan produk", "Permintaan ambil sendiri", "Pesanan diserahkan kepada kakitangan"],
        caution: "Antcore tidak mereka stok, status kurier, atau diskaun."
      },
      zh: {
        h1: "给零售店用的目录回答",
        lede: "产品问题用您上传的目录。实时订单或库存查询会交给您的团队，除非这条事实已经在您的资料里。",
        inn: "蓝色 M 码还有吗？",
        out: "我只能确认您目录里写的。实时订单可以由您的团队查。",
        qIn: "我的订单什么时候到？",
        qOut: "配送进度留在您的团队那里，除非状态已经写在客户记录里。",
        slotLead: "如果您用预约日历收自取，可以选择一个自取时间。",
        picked: "{time} 的自取请求已交给您的团队。",
        hands: ["产品问题", "自取请求", "订单交给同事"],
        caution: "Antcore 不会编库存、快递状态或折扣。"
      }
    },
    {
      id: "beauty",
      name: { en: "Beauty & Wellness", ms: "Kecantikan & kesejahteraan", zh: "美容与健康" },
      slots: ["10:30", "11:30", "14:30", "16:30"],
      en: {
        h1: "Book the treatment. Keep the advice with your team.",
        lede: "Treatment names and prices come from your menu. A medical question goes to a person.",
        inn: "Can I book a facial on Saturday?",
        out: "Saturday 11:30 is open on your calendar. I can send the request.",
        qIn: "How much is the signature facial?",
        qOut: "The price is the one on your price list. I will not make one up.",
        slotLead: "Choose a treatment time. Your team confirms the booking.",
        picked: "Treatment request for {time} is with your team.",
        hands: ["Booking request", "Price from your menu", "Question for a therapist"],
        caution: "This is not medical advice."
      },
      ms: {
        h1: "Tempah rawatan. Nasihat kekal dengan pasukan anda.",
        lede: "Nama rawatan dan harga datang dari menu anda. Soalan perubatan pergi kepada seseorang.",
        inn: "Boleh saya tempah facial pada hari Sabtu?",
        out: "Sabtu 11:30 kosong pada kalendar anda. Saya boleh hantar permintaan itu.",
        qIn: "Berapa harga facial istimewa?",
        qOut: "Harganya ialah harga pada senarai anda. Saya tidak akan mereka.",
        slotLead: "Pilih masa rawatan. Pasukan anda mengesahkan tempahan.",
        picked: "Permintaan rawatan untuk {time} ada pada pasukan anda.",
        hands: ["Permintaan tempahan", "Harga dari menu anda", "Soalan untuk terapi"],
        caution: "Ini bukan nasihat perubatan."
      },
      zh: {
        h1: "预约护理。建议仍由您的团队来给。",
        lede: "护理名称和价格来自您的菜单。医疗问题会交给人。",
        inn: "星期六可以预约面部护理吗？",
        out: "您的日历上，周六 11:30 是空的。我可以送出这个请求。",
        qIn: "招牌面部护理多少钱？",
        qOut: "价格是您价目表上的价格。我不会编。",
        slotLead: "选择一个护理时间。由您的团队确认预约。",
        picked: "{time} 的护理请求已交给您的团队。",
        hands: ["预约请求", "您菜单上的价格", "交给护理师的问题"],
        caution: "这不是医疗建议。"
      }
    },
    {
      id: "education",
      name: { en: "Education / Tuition", ms: "Pendidikan / Tuisyen", zh: "教育 / 补习" },
      slots: ["10:00", "11:00", "14:00", "16:00"],
      en: {
        h1: "Class questions, then a real timetable slot",
        lede: "Fees, subjects and class times come from the notes you upload.",
        inn: "Do you have a Saturday class?",
        out: "Saturday 10:00 is open for a trial, from your timetable.",
        qIn: "What is the monthly fee?",
        qOut: "The fee is the one in your notes. I will not invent it.",
        slotLead: "Choose a trial-class time. Your centre still confirms it.",
        picked: "Trial request for {time} is with your centre.",
        hands: ["Enrolment enquiry", "Class request", "Question for a teacher"],
        caution: "Antcore does not invent a syllabus or a fee."
      },
      ms: {
        h1: "Soalan kelas, kemudian slot jadual yang sebenar",
        lede: "Yuran, subjek dan waktu kelas datang dari nota yang anda muat naik.",
        inn: "Ada kelas hari Sabtu?",
        out: "Sabtu 10:00 kosong untuk kelas percubaan, dari jadual anda.",
        qIn: "Berapa yuran sebulan?",
        qOut: "Yuran itu ialah yuran dalam nota anda. Saya tidak akan mereka.",
        slotLead: "Pilih masa kelas percubaan. Pusat anda masih mengesahkannya.",
        picked: "Permintaan percubaan untuk {time} ada pada pusat anda.",
        hands: ["Pertanyaan pendaftaran", "Permintaan kelas", "Soalan untuk guru"],
        caution: "Antcore tidak mereka sukatan atau yuran."
      },
      zh: {
        h1: "先回答课程问题，再给一个真实的时段",
        lede: "学费、科目和上课时间来自您上传的资料。",
        inn: "星期六有课吗？",
        out: "按您的时间表，周六 10:00 可以约一节试课。",
        qIn: "一个月学费多少？",
        qOut: "学费是您资料里的数字。我不会编。",
        slotLead: "选择一个试课时间。仍由您的中心确认。",
        picked: "{time} 的试课请求已交给您的中心。",
        hands: ["报名咨询", "课程请求", "交给老师的问题"],
        caution: "Antcore 不会编课程大纲或学费。"
      }
    },
    {
      id: "realestate",
      name: { en: "Real Estate", ms: "Hartanah", zh: "房地产" },
      slots: ["10:00", "11:30", "14:30", "16:00"],
      en: {
        h1: "Listing questions and viewing times",
        lede: "Prices and unit details come from the listings you uploaded. A viewing is a request on your calendar.",
        inn: "Can I view the unit this weekend?",
        out: "Sunday 11:30 is free for a viewing request.",
        qIn: "What is the asking price?",
        qOut: "I will quote only the price in your listing notes.",
        slotLead: "Choose a viewing time. An agent still confirms it.",
        picked: "Viewing request for {time} is with your agent.",
        hands: ["Viewing request", "Listing question", "Agent handover"],
        caution: "Antcore does not invent a price, a tenure, or a legal claim about a property."
      },
      ms: {
        h1: "Soalan hartanah dan masa lawatan",
        lede: "Harga dan butiran unit datang dari senarai yang anda muat naik. Lawatan ialah permintaan pada kalendar anda.",
        inn: "Boleh saya lihat unit ini hujung minggu?",
        out: "Ahad 11:30 kosong untuk permintaan lawatan.",
        qIn: "Berapa harga yang diminta?",
        qOut: "Saya hanya akan sebut harga dalam nota senarai anda.",
        slotLead: "Pilih masa lawatan. Ejen masih mengesahkannya.",
        picked: "Permintaan lawatan untuk {time} ada pada ejen anda.",
        hands: ["Permintaan lawatan", "Soalan hartanah", "Serahan kepada ejen"],
        caution: "Antcore tidak mereka harga, pegangan, atau tuntutan undang-undang tentang hartanah."
      },
      zh: {
        h1: "房源问题和看房时间",
        lede: "价格和单位资料来自您上传的房源。看房是您日历上的一个请求。",
        inn: "这个周末可以看这套单位吗？",
        out: "周日 11:30 可以提交看房请求。",
        qIn: "要价是多少？",
        qOut: "我只会报您房源资料里的价格。",
        slotLead: "选择一个看房时间。仍由经纪确认。",
        picked: "{time} 的看房请求已交给您的经纪。",
        hands: ["看房请求", "房源问题", "交给经纪"],
        caution: "Antcore 不会编价格、产权，或关于房产的法律说法。"
      }
    },
    {
      id: "automotive",
      name: { en: "Automotive", ms: "Automotif", zh: "汽车" },
      slots: ["09:00", "10:00", "14:00", "16:00"],
      en: {
        h1: "Workshop questions and service times",
        lede: "Service items and prices come from your list. A slot is a request for the workshop.",
        inn: "Can I book a service on Friday?",
        out: "Friday 10:00 is open. I can send the request to the workshop.",
        qIn: "How much is a regular service?",
        qOut: "The figure comes from your price list.",
        slotLead: "Choose a service time. The workshop still confirms it.",
        picked: "Service request for {time} is with the workshop.",
        hands: ["Service request", "Price from your list", "Question for a mechanic"],
        caution: "Antcore does not invent a quote or a diagnosis of the car."
      },
      ms: {
        h1: "Soalan bengkel dan masa servis",
        lede: "Item servis dan harga datang dari senarai anda. Slot ialah permintaan untuk bengkel.",
        inn: "Boleh saya tempah servis pada hari Jumaat?",
        out: "Jumaat 10:00 kosong. Saya boleh hantar permintaan itu ke bengkel.",
        qIn: "Berapa harga servis biasa?",
        qOut: "Angka itu datang dari senarai harga anda.",
        slotLead: "Pilih masa servis. Bengkel masih mengesahkannya.",
        picked: "Permintaan servis untuk {time} ada pada bengkel.",
        hands: ["Permintaan servis", "Harga dari senarai anda", "Soalan untuk mekanik"],
        caution: "Antcore tidak mereka sebut harga atau diagnosis kereta."
      },
      zh: {
        h1: "车间问题和保养时间",
        lede: "保养项目和价格来自您的清单。时段是交给车间的请求。",
        inn: "星期五可以预约保养吗？",
        out: "周五 10:00 是空的。我可以把请求交给车间。",
        qIn: "常规保养多少钱？",
        qOut: "数字来自您的价目表。",
        slotLead: "选择一个保养时间。仍由车间确认。",
        picked: "{time} 的保养请求已交给车间。",
        hands: ["保养请求", "您清单上的价格", "交给技师的问题"],
        caution: "Antcore 不会编报价，也不会诊断车辆。"
      }
    },
    {
      id: "professional",
      name: { en: "Professional Services", ms: "Perkhidmatan profesional", zh: "专业服务" },
      slots: ["09:30", "11:00", "14:00", "15:30"],
      en: {
        h1: "A calm front desk for client work",
        lede: "Your service notes answer the first questions. A regulated answer stays with a qualified person on your team.",
        inn: "Can we set a call this week?",
        out: "Thursday 15:30 is open for a call request.",
        qIn: "What do you need before the first meeting?",
        qOut: "I will list only what your intake notes say.",
        slotLead: "Choose a call time. Your team still confirms it.",
        picked: "Call request for {time} is with your team.",
        hands: ["Call request", "Intake notes", "Handover to a specialist"],
        caution: "Regulated advice stays with your qualified staff."
      },
      ms: {
        h1: "Kaunter depan yang tenang untuk kerja pelanggan",
        lede: "Nota perkhidmatan anda menjawab soalan pertama. Jawapan yang dikawal kekal dengan orang yang berkelayakan dalam pasukan anda.",
        inn: "Boleh kita tetapkan panggilan minggu ini?",
        out: "Khamis 15:30 kosong untuk permintaan panggilan.",
        qIn: "Apa yang anda perlukan sebelum mesyuarat pertama?",
        qOut: "Saya hanya akan senaraikan apa yang nota pengambilan anda kata.",
        slotLead: "Pilih masa panggilan. Pasukan anda masih mengesahkannya.",
        picked: "Permintaan panggilan untuk {time} ada pada pasukan anda.",
        hands: ["Permintaan panggilan", "Nota pengambilan", "Serahan kepada pakar"],
        caution: "Nasihat yang dikawal kekal dengan kakitangan anda yang berkelayakan."
      },
      zh: {
        h1: "给客户工作用的安静前台",
        lede: "您的服务资料回答第一个问题。受监管的回答留给团队里有资质的人。",
        inn: "这周可以约一通电话吗？",
        out: "周四 15:30 可以提交通话请求。",
        qIn: "第一次见面之前需要准备什么？",
        qOut: "我只会列出您接待资料里写的。",
        slotLead: "选择一个通话时间。仍由您的团队确认。",
        picked: "{time} 的通话请求已交给您的团队。",
        hands: ["通话请求", "接待资料", "交给专业人员"],
        caution: "受监管的建议留给您有资质的同事。"
      }
    },
    {
      id: "law",
      name: { en: "Law / Legal", ms: "Undang-undang / Guaman", zh: "法律" },
      slots: ["09:30", "11:00", "14:00", "16:00"],
      en: {
        h1: "Intake and a consult time. The advice stays with the lawyer.",
        lede: "The assistant can collect the matter and offer a consultation slot. It answers only from your notes.",
        inn: "Can I book a consultation?",
        out: "Tuesday 14:00 is open for a consult request.",
        qIn: "Do I have a case?",
        qOut: "That question goes to your lawyer. I can book the consult and keep the notes.",
        slotLead: "Choose a consultation time. A lawyer still confirms it.",
        picked: "Consult request for {time} is with your firm.",
        hands: ["Consult request", "Matter summary", "Handed to a lawyer"],
        caution: "Antcore does not give legal advice."
      },
      ms: {
        h1: "Pengambilan dan masa rundingan. Nasihat kekal dengan peguam.",
        lede: "Pembantu boleh kumpul perkara dan tawarkan slot rundingan. Ia menjawab hanya dari nota anda.",
        inn: "Boleh saya tempah rundingan?",
        out: "Selasa 14:00 kosong untuk permintaan rundingan.",
        qIn: "Adakah saya ada kes?",
        qOut: "Soalan itu pergi kepada peguam anda. Saya boleh tempah rundingan dan simpan nota.",
        slotLead: "Pilih masa rundingan. Peguam masih mengesahkannya.",
        picked: "Permintaan rundingan untuk {time} ada pada firma anda.",
        hands: ["Permintaan rundingan", "Ringkasan perkara", "Diserahkan kepada peguam"],
        caution: "Antcore tidak memberi nasihat undang-undang."
      },
      zh: {
        h1: "先做接待，再约咨询。意见留给律师。",
        lede: "助手可以收集事由并提供咨询时段。它只根据您的资料回答。",
        inn: "可以预约咨询吗？",
        out: "周二 14:00 可以提交咨询请求。",
        qIn: "我有案子吗？",
        qOut: "这个问题交给您的律师。我可以预约咨询并留下记录。",
        slotLead: "选择一个咨询时间。仍由律师确认。",
        picked: "{time} 的咨询请求已交给您的事务所。",
        hands: ["咨询请求", "事由摘要", "交给律师"],
        caution: "Antcore 不提供法律意见。"
      }
    },
    {
      id: "technology",
      name: { en: "Technology", ms: "Teknologi", zh: "科技" },
      slots: ["10:00", "11:30", "15:00", "16:30"],
      en: {
        h1: "Answer from your docs, then offer a demo",
        lede: "Product answers come from the documents you upload. A demo is a request on your calendar.",
        inn: "Does the plan include WhatsApp?",
        out: "I will answer from your product notes, then offer a demo time.",
        qIn: "What are your support hours?",
        qOut: "Support hours come from your notes.",
        slotLead: "Choose a demo time. Your team still confirms it.",
        picked: "Demo request for {time} is with your team.",
        hands: ["Product question", "Demo request", "Handed to support"],
        caution: "Antcore does not invent a feature that is not in your docs."
      },
      ms: {
        h1: "Jawab dari dokumen anda, kemudian tawarkan demo",
        lede: "Jawapan produk datang dari dokumen yang anda muat naik. Demo ialah permintaan pada kalendar anda.",
        inn: "Adakah pelan ini termasuk WhatsApp?",
        out: "Saya akan jawab dari nota produk anda, kemudian tawarkan masa demo.",
        qIn: "Apa waktu sokongan anda?",
        qOut: "Waktu sokongan datang dari nota anda.",
        slotLead: "Pilih masa demo. Pasukan anda masih mengesahkannya.",
        picked: "Permintaan demo untuk {time} ada pada pasukan anda.",
        hands: ["Soalan produk", "Permintaan demo", "Diserahkan kepada sokongan"],
        caution: "Antcore tidak mereka ciri yang tiada dalam dokumen anda."
      },
      zh: {
        h1: "先按您的文档回答，再约一次演示",
        lede: "产品回答来自您上传的文档。演示是您日历上的一个请求。",
        inn: "这个方案包含 WhatsApp 吗？",
        out: "我会按您的产品资料回答，然后提供一个演示时间。",
        qIn: "你们的支持时间是？",
        qOut: "支持时间来自您的资料。",
        slotLead: "选择一个演示时间。仍由您的团队确认。",
        picked: "{time} 的演示请求已交给您的团队。",
        hands: ["产品问题", "演示请求", "交给支持"],
        caution: "文档里没有的功能，Antcore 不会编。"
      }
    },
    {
      id: "advertising",
      name: { en: "Advertising / Marketing", ms: "Pengiklanan / Pemasaran", zh: "广告 / 营销" },
      slots: ["10:00", "11:30", "14:30", "16:00"],
      en: {
        h1: "Take the brief, then book the call",
        lede: "The assistant can collect a campaign brief and offer a call. Your team confirms the plan.",
        inn: "Can you help with a campaign for our clinic?",
        out: "I can take the brief and hold a call request. A person on your team confirms the plan.",
        qIn: "How much does a month of ads cost?",
        qOut: "I will use only the figures in your notes. I will not invent a media budget.",
        slotLead: "Choose a call time. A strategist still confirms it.",
        picked: "Call request for {time} is with your team.",
        hands: ["Brief received", "Call request", "Handed to your strategist"],
        caution: "Antcore does not buy ads or promise a result."
      },
      ms: {
        h1: "Ambil ringkasan, kemudian tempah panggilan",
        lede: "Pembantu boleh kumpul ringkasan kempen dan tawarkan panggilan. Pasukan anda mengesahkan rancangan.",
        inn: "Boleh bantu kempen untuk klinik kami?",
        out: "Saya boleh ambil ringkasan dan simpan permintaan panggilan. Seseorang dalam pasukan anda mengesahkan rancangan.",
        qIn: "Berapa kos iklan sebulan?",
        qOut: "Saya hanya akan guna angka dalam nota anda. Saya tidak akan mereka bajet media.",
        slotLead: "Pilih masa panggilan. Pakar strategi masih mengesahkannya.",
        picked: "Permintaan panggilan untuk {time} ada pada pasukan anda.",
        hands: ["Ringkasan diterima", "Permintaan panggilan", "Diserahkan kepada pakar strategi"],
        caution: "Antcore tidak membeli iklan atau menjanjikan hasil."
      },
      zh: {
        h1: "先收下简报，再约一通电话",
        lede: "助手可以收集活动简报并提供通话。方案由您的团队确认。",
        inn: "可以帮我们诊所做一个活动吗？",
        out: "我可以收下简报并保留通话请求。您团队里的人确认方案。",
        qIn: "一个月广告要多少钱？",
        qOut: "我只用您资料里的数字。我不会编媒体预算。",
        slotLead: "选择一个通话时间。仍由策略同事确认。",
        picked: "{time} 的通话请求已交给您的团队。",
        hands: ["已收到简报", "通话请求", "交给策略同事"],
        caution: "Antcore 不代买广告，也不承诺效果。"
      }
    },
    {
      id: "other",
      name: { en: "Other", ms: "Lain-lain", zh: "其他" },
      slots: ["10:00", "11:30", "14:00", "16:00"],
      en: {
        h1: "The same workspace, for the trade you actually run",
        lede: "Upload your prices, services and the questions customers ask. Antcore answers from those notes, offers a free slot, and hands the chat to your team.",
        inn: "Can I book a visit?",
        out: "Tomorrow 10:00 is open. I can send that request to your team.",
        qIn: "How much is this service?",
        qOut: "The price is the one in your notes.",
        slotLead: "Choose a visit time. Your team still confirms it.",
        picked: "Visit request for {time} is with your team.",
        hands: ["Visit request", "Answer from your notes", "Handed to your team"],
        caution: "If your trade is not in the list, pick Other and teach Antcore with your own knowledge. No backend change is required."
      },
      ms: {
        h1: "Ruang kerja yang sama, untuk perniagaan yang anda jalankan",
        lede: "Muat naik harga, perkhidmatan dan soalan yang pelanggan tanya. Antcore menjawab dari nota itu, menawarkan slot kosong, dan menyerahkan sembang kepada pasukan anda.",
        inn: "Boleh saya tempah lawatan?",
        out: "Esok 10:00 kosong. Saya boleh hantar permintaan itu kepada pasukan anda.",
        qIn: "Berapa harga perkhidmatan ini?",
        qOut: "Harganya ialah harga dalam nota anda.",
        slotLead: "Pilih masa lawatan. Pasukan anda masih mengesahkannya.",
        picked: "Permintaan lawatan untuk {time} ada pada pasukan anda.",
        hands: ["Permintaan lawatan", "Jawapan dari nota anda", "Diserahkan kepada pasukan anda"],
        caution: "Jika perniagaan anda tiada dalam senarai, pilih Lain-lain dan ajar Antcore dengan pengetahuan anda sendiri. Tiada perubahan kod backend diperlukan."
      },
      zh: {
        h1: "同一套工作台，给您真正在做的生意",
        lede: "上传价格、服务，以及顾客会问的问题。Antcore 按这些资料回答，提供一个空档，并把对话交给您的团队。",
        inn: "可以预约一次到访吗？",
        out: "明天 10:00 是空的。我可以把这个请求交给您的团队。",
        qIn: "这项服务多少钱？",
        qOut: "价格是您资料里的价格。",
        slotLead: "选择一个到访时间。仍由您的团队确认。",
        picked: "{time} 的到访请求已交给您的团队。",
        hands: ["到访请求", "按您的资料回答", "交给您的团队"],
        caution: "如果列表里没有您的行业，选“其他”，用您自己的知识教 Antcore。不需要改后端代码。"
      }
    }
  ];

  function esc(value) {
    return String(value).replace(/[&<>"']/g, function (ch) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[ch];
    });
  }

  function paintIndustryMenu(lang) {
    var menu = document.getElementById("ind-menu");
    if (!menu) return;
    var code = lang === "ms" || lang === "zh" ? lang : "en";
    var all = { en: "All industries", ms: "Semua industri", zh: "全部行业" };
    var html = '<a class="all" href="/industries">' + esc(all[code]) + "</a>";
    industries.forEach(function (row) {
      html += '<a href="/industries/' + row.id + '">' + esc(row.name[code] || row.name.en) + "</a>";
    });
    menu.innerHTML = html;
  }

  window.ANTCORE_INDUSTRIES = industries;
  window.antcoreIndustry = function (slug) {
    var key = String(slug || "").toLowerCase();
    var id = aliases[key] || key;
    for (var i = 0; i < industries.length; i++) {
      if (industries[i].id === id) return industries[i];
    }
    return null;
  };
  window.paintIndustryMenu = paintIndustryMenu;

  if (typeof window.applyLandingLang === "function") {
    var previous = window.applyLandingLang;
    window.applyLandingLang = function (lang, opts) {
      previous(lang, opts);
      paintIndustryMenu(lang);
    };
  }

  function closeNavMenus() {
    document.querySelectorAll(".indrop .menu").forEach(function (menu) { menu.hidden = true; });
    document.querySelectorAll(".indrop-btn").forEach(function (button) {
      button.setAttribute("aria-expanded", "false");
    });
  }
  document.querySelectorAll(".indrop").forEach(function (drop) {
    var button = drop.querySelector(".indrop-btn");
    var menu = drop.querySelector(".menu");
    if (!button || !menu) return;
    button.addEventListener("click", function (event) {
      event.preventDefault();
      event.stopPropagation();
      var willOpen = menu.hidden;
      closeNavMenus();
      if (willOpen) {
        menu.hidden = false;
        button.setAttribute("aria-expanded", "true");
      }
    });
    menu.addEventListener("click", function (event) {
      event.stopPropagation();
      if (event.target.closest("a")) closeNavMenus();
    });
  });
  document.addEventListener("click", closeNavMenus);
})();
